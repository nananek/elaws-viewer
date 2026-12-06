package egov

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strings"
	"sync"
	"time"
)

const baseURL = "https://laws.e-gov.go.jp/api/2"

type Client struct {
	http    *http.Client
	base    string
	mu      sync.Mutex
	lastReq time.Time
}

func NewClient() *Client {
	return &Client{
		http: &http.Client{Timeout: 45 * time.Second},
		base: baseURL,
	}
}

type LawInfo struct {
	LawType          string `json:"law_type"`
	LawID            string `json:"law_id"`
	LawNum           string `json:"law_num"`
	PromulgationDate string `json:"promulgation_date"`
}

type RevisionInfo struct {
	LawRevisionID            string  `json:"law_revision_id"`
	LawType                  string  `json:"law_type"`
	LawTitle                 string  `json:"law_title"`
	LawTitleKana             *string `json:"law_title_kana"`
	Category                 *string `json:"category"`
	AmendmentPromulgateDate  *string `json:"amendment_promulgate_date"`
	AmendmentEnforcementDate *string `json:"amendment_enforcement_date"`
	CurrentRevisionStatus    string  `json:"current_revision_status"`
}

type LawListItem struct {
	LawInfo      LawInfo      `json:"law_info"`
	RevisionInfo RevisionInfo `json:"revision_info"`
}

type LawList struct {
	TotalCount int           `json:"total_count"`
	Count      int           `json:"count"`
	NextOffset int           `json:"next_offset"`
	Laws       []LawListItem `json:"laws"`
}

type SearchParams struct {
	LawTitle string
	LawNum   string
	Category string
	Offset   int
	Limit    int
}

func (c *Client) throttle() {
	c.mu.Lock()
	defer c.mu.Unlock()
	const minGap = 1100 * time.Millisecond
	if wait := time.Until(c.lastReq.Add(minGap)); wait > 0 {
		time.Sleep(wait)
	}
	c.lastReq = time.Now()
}

func (c *Client) get(ctx context.Context, rawURL string) ([]byte, error) {
	c.throttle()
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, rawURL, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", "elaws-viewer/1 (+https://github.com/nananek/elaws-viewer)")
	resp, err := c.http.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		body, _ := io.ReadAll(io.LimitReader(resp.Body, 4096))
		return nil, fmt.Errorf("e-Gov %s: %s", resp.Status, strings.TrimSpace(string(body)))
	}
	return io.ReadAll(io.LimitReader(resp.Body, 64<<20))
}

func (c *Client) SearchLaws(ctx context.Context, p SearchParams) (*LawList, error) {
	q := url.Values{}
	q.Set("response_format", "json")
	if p.LawTitle != "" {
		q.Set("law_title", p.LawTitle)
	}
	if p.LawNum != "" {
		q.Set("law_num", p.LawNum)
	}
	if p.Category != "" {
		q.Set("category", p.Category)
	}
	if p.Limit <= 0 {
		p.Limit = 30
	}
	q.Set("offset", fmt.Sprintf("%d", p.Offset))
	q.Set("limit", fmt.Sprintf("%d", p.Limit))
	raw, err := c.get(ctx, c.base+"/laws?"+q.Encode())
	if err != nil {
		return nil, err
	}
	var out LawList
	if err := json.Unmarshal(raw, &out); err != nil {
		return nil, err
	}
	if out.Laws == nil {
		out.Laws = []LawListItem{}
	}
	return &out, nil
}

type lawRevisionsResponse struct {
	LawInfo   LawInfo        `json:"law_info"`
	Revisions []RevisionInfo `json:"revisions"`
}

// SearchLawRevisions returns every revision e-Gov knows for a law, including
// past and not-yet-enforced ones. `/laws` only returns the current revision,
// so this must use the dedicated `/law_revisions/{law_id_or_num}` endpoint.
func (c *Client) SearchLawRevisions(ctx context.Context, lawIDOrNum string) (*LawList, error) {
	raw, err := c.get(ctx, c.base+"/law_revisions/"+url.PathEscape(lawIDOrNum))
	if err != nil {
		return nil, err
	}
	var resp lawRevisionsResponse
	if err := json.Unmarshal(raw, &resp); err != nil {
		return nil, err
	}
	return revisionsToList(resp), nil
}

func revisionsToList(resp lawRevisionsResponse) *LawList {
	out := &LawList{
		TotalCount: len(resp.Revisions),
		Count:      len(resp.Revisions),
		Laws:       make([]LawListItem, 0, len(resp.Revisions)),
	}
	for _, rev := range resp.Revisions {
		out.Laws = append(out.Laws, LawListItem{
			LawInfo:      resp.LawInfo,
			RevisionInfo: rev,
		})
	}
	return out
}

func (c *Client) FetchLawXML(ctx context.Context, idOrRevision string) (string, error) {
	raw, err := c.get(ctx, c.base+"/law_data/"+url.PathEscape(idOrRevision)+"?response_format=xml")
	if err != nil {
		return "", err
	}
	return string(raw), nil
}
