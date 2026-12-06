package model

// LawNode is the structured representation rendered by the web viewer and
// consumed by the Android client. Anchors are stable position keys such as
// 条400/項1/文1 or 前0/項1/文.
type LawNode struct {
	Anchor   string     `json:"anchor"`
	Row      int        `json:"row"`
	Kind     string     `json:"kind"`
	Text     string     `json:"text"`
	Children []*LawNode `json:"children,omitempty"`
}

type LawBody struct {
	LawID           string     `json:"lawId"`
	LawNum          string     `json:"lawNum"`
	LawTitle        string     `json:"lawTitle"`
	EnforcementDate string     `json:"enforcementDate"`
	Nodes           []*LawNode `json:"nodes"`
}

type DownloadedLaw struct {
	UUID       string  `json:"uuid"`
	LawNum     string  `json:"lawNum"`
	LawTitle   string  `json:"lawTitle"`
	LawEdition string  `json:"lawEdition"`
	LawNo      string  `json:"lawNo"`
	Filename   string  `json:"filename"`
	AutoLatest bool    `json:"autoLatest"`
	Filepath   string  `json:"filepath"`
	Order      int     `json:"order"`
	Title      string  `json:"title"`
	AddedDate  *string `json:"addedDate"`
	Mishiko    string  `json:"mishikoLawNum"`
	IsDeleted  bool    `json:"isDeleted"`
	CreatedAt  string  `json:"createdAt"`
	UpdatedAt  string  `json:"updatedAt"`
}

type Selection struct {
	UUID                       string  `json:"uuid"`
	LawNo                      string  `json:"lawNo"`
	Style                      int     `json:"style"`
	Row                        int     `json:"row"`
	StartIndexInRow            int     `json:"startIndexInRow"`
	StartAnchor                string  `json:"startAnchor"`
	EndAnchor                  string  `json:"endAnchor"`
	StartString                string  `json:"startString"`
	StartStringOccurrenceIndex int     `json:"startStringOccurrenceIndex"`
	EndString                  *string `json:"endString"`
	Notes                      *string `json:"notes"`
	EmbeddedObjectTextRep      *string `json:"embeddedObjectTextRep"`
	HasEmbeddedObject          bool    `json:"hasEmbeddedObject"`
	HasAttributedString        bool    `json:"hasAttributedString"`
	IsDeleted                  bool    `json:"isDeleted"`
	CreatedAt                  string  `json:"createdAt"`
	UpdatedAt                  string  `json:"updatedAt"`
}

type Bookmark struct {
	UUID      string  `json:"uuid"`
	LawNo     string  `json:"lawNo"`
	Filepath  string  `json:"filepath"`
	Anchor    string  `json:"anchor"`
	Row       int     `json:"row"`
	Title     string  `json:"title"`
	Notes     *string `json:"notes"`
	Order     int     `json:"order"`
	IsDeleted bool    `json:"isDeleted"`
	CreatedAt string  `json:"createdAt"`
	UpdatedAt string  `json:"updatedAt"`
}

type TagEntity struct {
	TagNumber int    `json:"tagNumber"`
	Order     int    `json:"order"`
	Title     string `json:"title"`
	ColorType int    `json:"colorType"`
	IsDeleted bool   `json:"isDeleted"`
}

type Tag struct {
	UUID      string `json:"uuid"`
	LawNo     string `json:"lawNo"`
	Anchor    string `json:"anchor"`
	TagNumber int    `json:"tagNumber"`
	IsDeleted bool   `json:"isDeleted"`
}

type Folder struct {
	UUID       string  `json:"uuid"`
	Title      string  `json:"title"`
	ParentUUID *string `json:"parentUuid"`
	Order      int     `json:"order"`
	Path       string  `json:"path"`
	Filepath   string  `json:"filepath,omitempty"`
	IsDeleted  bool    `json:"isDeleted,omitempty"`
	CreatedAt  string  `json:"createdAt"`
	UpdatedAt  string  `json:"updatedAt"`
}

type UserTab struct {
	LawID string `json:"lawId"`
	Title string `json:"title"`
}

type SearchHit struct {
	LawID    string `json:"lawId"`
	LawTitle string `json:"lawTitle"`
	Anchor   string `json:"anchor"`
	Row      int    `json:"row"`
	Snippet  string `json:"snippet"`
}

// RoppoItem is one law inside a 六法 set. LawID is optional; it is filled
// when the client resolves the current e-Gov law for a title.
type RoppoItem struct {
	UUID       string  `json:"uuid"`
	LawTitle   string  `json:"lawTitle"`
	LawID      *string `json:"lawId,omitempty"`
	AutoLatest bool    `json:"autoLatest"`
	Order      int     `json:"order"`
}

type RoppoGroup struct {
	UUID  string       `json:"uuid"`
	Title string       `json:"title"`
	Order int          `json:"order"`
	Items []*RoppoItem `json:"items"`
}

// RoppoSet is a named, ordered reading list of laws. Built-in sets are the
// official 司法試験六法 / 予備試験六法 and are read-only. Custom sets (e.g.
// マイセレクト六法 or a user-created 税法六法) are editable.
type RoppoSet struct {
	UUID      string        `json:"uuid"`
	Slug      string        `json:"slug,omitempty"`
	Name      string        `json:"name"`
	Builtin   bool          `json:"builtin"`
	ReadOnly  bool          `json:"readOnly"`
	Order     int           `json:"order"`
	Groups    []*RoppoGroup `json:"groups"`
	CreatedAt string        `json:"createdAt"`
	UpdatedAt string        `json:"updatedAt"`
}
