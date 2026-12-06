package egov

import (
	"context"
	"fmt"
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestSearchLawRevisionsReturnsEveryRevision(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/law_revisions/129AC0000000089" {
			t.Errorf("unexpected path: %s", r.URL.Path)
		}
		w.Header().Set("Content-Type", "application/json")
		fmt.Fprint(w, `{
			"law_info": {"law_type":"Act","law_id":"129AC0000000089","law_num":"明治二十九年法律第八十九号"},
			"revisions": [
				{"law_revision_id":"129AC0000000089_20260624_508AC0000000045","law_title":"民法","amendment_enforcement_date":"2026-06-24","current_revision_status":"CurrentEnforced"},
				{"law_revision_id":"129AC0000000089_20260401_506AC0000000033","law_title":"民法","amendment_enforcement_date":"2026-04-01","current_revision_status":"PreviousEnforced"}
			]}
		`)
	}))
	defer srv.Close()

	client := &Client{http: srv.Client(), base: srv.URL}
	got, err := client.SearchLawRevisions(context.Background(), "129AC0000000089")
	if err != nil {
		t.Fatalf("SearchLawRevisions: %v", err)
	}
	if got.TotalCount != 2 || len(got.Laws) != 2 {
		t.Fatalf("want 2 revisions, got total=%d laws=%d", got.TotalCount, len(got.Laws))
	}
	if got.Laws[0].LawInfo.LawID != "129AC0000000089" {
		t.Errorf("law id = %q", got.Laws[0].LawInfo.LawID)
	}
	if got.Laws[0].RevisionInfo.CurrentRevisionStatus != "CurrentEnforced" {
		t.Errorf("status = %q", got.Laws[0].RevisionInfo.CurrentRevisionStatus)
	}
	if got.Laws[1].RevisionInfo.AmendmentEnforcementDate == nil ||
		*got.Laws[1].RevisionInfo.AmendmentEnforcementDate != "2026-04-01" {
		t.Errorf("past enforcement date = %v", got.Laws[1].RevisionInfo.AmendmentEnforcementDate)
	}
}
