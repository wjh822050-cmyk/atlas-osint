package main

import (
	"bufio"
	"database/sql"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"

	_ "modernc.org/sqlite"
)

type articlePage struct {
	Items      []Article
	Total      int64
	NextCursor string
	HasMore    bool
}

func openArticleDB(dataDir string) (*sql.DB, error) {
	if err := os.MkdirAll(dataDir, 0750); err != nil {
		return nil, err
	}
	path := filepath.ToSlash(filepath.Join(dataDir, "atlas.db"))
	dsn := "file:" + path + "?_pragma=journal_mode(WAL)&_pragma=synchronous(NORMAL)&_busy_timeout=5000"
	db, err := sql.Open("sqlite", dsn)
	if err != nil {
		return nil, err
	}
	db.SetMaxOpenConns(4)
	db.SetMaxIdleConns(4)
	if err = db.Ping(); err != nil {
		_ = db.Close()
		return nil, err
	}
	schema := []string{
		"CREATE TABLE IF NOT EXISTS articles (id TEXT PRIMARY KEY, sort_ns INTEGER NOT NULL, payload BLOB NOT NULL)",
		"CREATE INDEX IF NOT EXISTS idx_articles_timeline ON articles(sort_ns DESC, id DESC)",
		"CREATE TABLE IF NOT EXISTS app_meta (key TEXT PRIMARY KEY, value INTEGER NOT NULL)",
		"INSERT OR IGNORE INTO app_meta(key, value) VALUES('article_count', (SELECT COUNT(*) FROM articles))",
		"CREATE TRIGGER IF NOT EXISTS articles_count_insert AFTER INSERT ON articles BEGIN UPDATE app_meta SET value=value+1 WHERE key='article_count'; END",
		"CREATE TRIGGER IF NOT EXISTS articles_count_delete AFTER DELETE ON articles BEGIN UPDATE app_meta SET value=value-1 WHERE key='article_count'; END",
	}
	for _, statement := range schema {
		if _, err = db.Exec(statement); err != nil {
			_ = db.Close()
			return nil, err
		}
	}
	return db, nil
}

func articleSortTime(a Article) int64 {
	t := articleTime(a)
	if t.IsZero() {
		t = a.CollectedAt
	}
	return t.UTC().UnixNano()
}

func insertArticleIfNew(db *sql.DB, a Article) (bool, error) {
	if db == nil {
		return false, errors.New("article database is not initialized")
	}
	if strings.TrimSpace(a.ID) == "" {
		a.ID = a.URL
	}
	if strings.TrimSpace(a.ID) == "" {
		return false, errors.New("article ID is empty")
	}
	payload, err := json.Marshal(a)
	if err != nil {
		return false, err
	}
	result, err := db.Exec(`
INSERT OR IGNORE INTO articles(id, sort_ns, payload) VALUES(?, ?, ?)
`, a.ID, articleSortTime(a), payload)
	if err != nil { return false, err }
	rows, err := result.RowsAffected()
	return rows == 1, err
}

func importLegacyArticles(db *sql.DB, path string) error {
	var count int64
	if err := db.QueryRow("SELECT value FROM app_meta WHERE key='article_count'").Scan(&count); err != nil {
		return err
	}
	if count > 0 {
		return nil
	}
	f, err := os.Open(path)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	if err != nil {
		return err
	}
	defer f.Close()

	tx, err := db.Begin()
	if err != nil {
		return err
	}
	stmt, err := tx.Prepare(`
INSERT OR IGNORE INTO articles(id, sort_ns, payload) VALUES(?, ?, ?)
`)
	if err != nil {
		_ = tx.Rollback()
		return err
	}
	defer stmt.Close()

	scanner := bufio.NewScanner(f)
	scanner.Buffer(make([]byte, 64*1024), 16<<20)
	line := 0
	for scanner.Scan() {
		line++
		var a Article
		if err := json.Unmarshal(scanner.Bytes(), &a); err != nil {
			continue
		}
		if a.ID == "" {
			a.ID = a.URL
		}
		if a.ID == "" {
			continue
		}
		payload, marshalErr := json.Marshal(a)
		if marshalErr != nil {
			_ = tx.Rollback()
			return fmt.Errorf("legacy article line %d: %w", line, marshalErr)
		}
		if _, err := stmt.Exec(a.ID, articleSortTime(a), payload); err != nil {
			_ = tx.Rollback()
			return fmt.Errorf("import legacy article line %d: %w", line, err)
		}
	}
	if err := scanner.Err(); err != nil {
		_ = tx.Rollback()
		return err
	}
	return tx.Commit()
}

func encodeArticleCursor(sortNS int64, id string) string {
	raw := strconv.FormatInt(sortNS, 10) + "\n" + id
	return base64.RawURLEncoding.EncodeToString([]byte(raw))
}

func decodeArticleCursor(cursor string) (int64, string, error) {
	raw, err := base64.RawURLEncoding.DecodeString(cursor)
	if err != nil {
		return 0, "", err
	}
	parts := strings.SplitN(string(raw), "\n", 2)
	if len(parts) != 2 || parts[1] == "" {
		return 0, "", errors.New("invalid article cursor")
	}
	ns, err := strconv.ParseInt(parts[0], 10, 64)
	if err != nil {
		return 0, "", err
	}
	return ns, parts[1], nil
}

func listArticlePage(db *sql.DB, limit int, cursor string) (articlePage, error) {
	if limit < 1 || limit > 200 {
		limit = 50
	}
	page := articlePage{Items: make([]Article, 0, limit)}
	if err := db.QueryRow("SELECT value FROM app_meta WHERE key='article_count'").Scan(&page.Total); err != nil {
		return page, err
	}

	var rows *sql.Rows
	var err error
	if cursor == "" {
		rows, err = db.Query("SELECT sort_ns, id, payload FROM articles ORDER BY sort_ns DESC, id DESC LIMIT ?", limit+1)
	} else {
		ns, id, decodeErr := decodeArticleCursor(cursor)
		if decodeErr != nil {
			return page, decodeErr
		}
		rows, err = db.Query(`
SELECT sort_ns, id, payload FROM articles
WHERE sort_ns < ? OR (sort_ns = ? AND id < ?)
ORDER BY sort_ns DESC, id DESC LIMIT ?
`, ns, ns, id, limit+1)
	}
	if err != nil {
		return page, err
	}
	defer rows.Close()

	type cursorRow struct {
		ns int64
		id string
		a  Article
	}
	found := make([]cursorRow, 0, limit+1)
	for rows.Next() {
		var item cursorRow
		var payload []byte
		if err := rows.Scan(&item.ns, &item.id, &payload); err != nil {
			return page, err
		}
		if err := json.Unmarshal(payload, &item.a); err != nil {
			continue
		}
		found = append(found, item)
	}
	if err := rows.Err(); err != nil {
		return page, err
	}
	page.HasMore = len(found) > limit
	if page.HasMore {
		found = found[:limit]
	}
	for _, item := range found {
		page.Items = append(page.Items, item.a)
	}
	if page.HasMore && len(found) > 0 {
		last := found[len(found)-1]
		page.NextCursor = encodeArticleCursor(last.ns, last.id)
	}
	return page, nil
}
