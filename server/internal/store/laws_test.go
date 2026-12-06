package store

import "testing"

func TestSetDownloadedLawAutoLatest(t *testing.T) {
	st := openTestStore(t)
	filename := "129AC0000000089_20260624_508AC0000000045"
	if _, err := st.UpsertDownloadedLaw(
		"明治二十九年法律第八十九号", "民法", "", filename,
	); err != nil {
		t.Fatal(err)
	}

	laws, err := st.ListDownloadedLaws()
	if err != nil {
		t.Fatal(err)
	}
	if len(laws) != 1 || laws[0].AutoLatest {
		t.Fatalf("new download should be pinned: %+v", laws)
	}

	if err := st.SetDownloadedLawAutoLatest(filename, true); err != nil {
		t.Fatal(err)
	}
	laws, err = st.ListDownloadedLaws()
	if err != nil {
		t.Fatal(err)
	}
	if !laws[0].AutoLatest {
		t.Fatal("autoLatest was not persisted")
	}

	if err := st.SetDownloadedLawAutoLatest(filename, false); err != nil {
		t.Fatal(err)
	}
	laws, err = st.ListDownloadedLaws()
	if err != nil {
		t.Fatal(err)
	}
	if laws[0].AutoLatest {
		t.Fatal("autoLatest=false was not persisted")
	}
}
