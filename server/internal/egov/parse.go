package egov

import (
	"bytes"
	"encoding/xml"
	"errors"
	"fmt"
	"io"
	"strings"

	"github.com/nananek/elaws-viewer/server/internal/model"
)

// Increment when the parsed shape changes. Cached law bodies are re-parsed on read.
const ParserVersion = 3

type xnode struct {
	Name     string
	Attr     map[string]string
	Text     string
	Children []*xnode
}

func parseTree(data []byte) (*xnode, error) {
	dec := xml.NewDecoder(bytes.NewReader(data))
	dec.Strict = true
	var stack []*xnode
	var root *xnode
	for {
		tok, err := dec.Token()
		if errors.Is(err, io.EOF) {
			break
		}
		if err != nil {
			return nil, err
		}
		switch t := tok.(type) {
		case xml.StartElement:
			n := &xnode{Name: t.Name.Local, Attr: make(map[string]string, len(t.Attr))}
			for _, a := range t.Attr {
				n.Attr[a.Name.Local] = a.Value
			}
			if len(stack) > 0 {
				p := stack[len(stack)-1]
				p.Children = append(p.Children, n)
			} else {
				root = n
			}
			stack = append(stack, n)
		case xml.CharData:
			if len(stack) > 0 {
				stack[len(stack)-1].Text += string(t)
			}
		case xml.EndElement:
			if len(stack) == 0 {
				return nil, errors.New("unbalanced XML")
			}
			stack = stack[:len(stack)-1]
		}
	}
	if root == nil {
		return nil, errors.New("empty XML")
	}
	return root, nil
}

func child(n *xnode, name string) *xnode {
	for _, c := range n.Children {
		if c.Name == name {
			return c
		}
	}
	return nil
}

// flattenText concatenates descendant text. Rt (ruby parenthetical) is
// dropped so the reading text stays clean, matching the Node parser.
func flattenText(n *xnode) string {
	if n == nil || n.Name == "Rt" {
		return ""
	}
	var b strings.Builder
	b.WriteString(n.Text)
	for _, c := range n.Children {
		b.WriteString(flattenText(c))
	}
	return b.String()
}

func textOf(n *xnode) string { return strings.TrimSpace(flattenText(n)) }

type walkCtx struct {
	row int
}

func ParseLawXML(xmlData string) (*model.LawBody, error) {
	root, err := parseTree([]byte(xmlData))
	if err != nil {
		return nil, err
	}

	var lawID, lawNum, lawTitle, enforcementDate string
	var law *xnode

	switch root.Name {
	case "law_data_response":
		for _, c := range root.Children {
			switch c.Name {
			case "law_info":
				if v := child(c, "law_id"); v != nil {
					lawID = textOf(v)
				}
				if v := child(c, "law_num"); v != nil {
					lawNum = textOf(v)
				}
			case "revision_info":
				if v := child(c, "law_title"); v != nil {
					lawTitle = textOf(v)
				}
				if v := child(c, "amendment_enforcement_date"); v != nil {
					enforcementDate = textOf(v)
				}
				if v := child(c, "law_revision_id"); v != nil {
					if s := textOf(v); s != "" {
						lawID = s
					}
				}
			case "law_full_text":
				law = child(c, "Law")
			}
		}
	case "Law":
		law = root
		if v := child(root, "LawNum"); v != nil {
			lawNum = textOf(v)
		}
	default:
		return nil, fmt.Errorf("unsupported root element <%s>", root.Name)
	}
	if law == nil {
		return nil, errors.New("no <Law> element")
	}
	lawBody := child(law, "LawBody")
	if lawBody == nil {
		return nil, errors.New("no <LawBody>")
	}
	if lawNum == "" {
		if v := child(law, "LawNum"); v != nil {
			lawNum = textOf(v)
		}
	}

	ctx := &walkCtx{}
	nodes := make([]*model.LawNode, 0)
	for _, c := range lawBody.Children {
		switch c.Name {
		case "LawTitle":
			if txt := textOf(c); txt != "" {
				ctx.row++
				if lawTitle == "" {
					lawTitle = txt
				}
				nodes = append(nodes, &model.LawNode{Anchor: "題名", Row: ctx.row, Kind: "lawTitle", Text: txt})
			}
		case "EnactStatement":
			if txt := textOf(c); txt != "" {
				ctx.row++
				nodes = append(nodes, &model.LawNode{
					Anchor: fmt.Sprintf("制定文/%d", ctx.row), Row: ctx.row, Kind: "enactStatement", Text: txt,
				})
			}
		case "TOC":
			// The viewer builds its own TOC from part/chapter/article nodes.
		case "Preamble":
			walkPreamble(c, ctx, &nodes)
		case "MainProvision", "SupplProvision":
			walkContainer(c, ctx, &nodes)
		}
	}

	return &model.LawBody{
		LawID:           lawID,
		LawNum:          lawNum,
		LawTitle:        lawTitle,
		EnforcementDate: enforcementDate,
		Nodes:           nodes,
	}, nil
}

func walkPreamble(n *xnode, ctx *walkCtx, out *[]*model.LawNode) {
	ctx.row++
	node := &model.LawNode{Anchor: "前0", Row: ctx.row, Kind: "preamble", Text: ""}
	paraIndex := 0
	directIndex := 0
	for _, c := range n.Children {
		switch c.Name {
		case "Paragraph":
			paraIndex++
			walkParagraph(c, ctx, "前0", paraIndex, &node.Children)
		case "Sentence":
			directIndex++
			ctx.row++
			node.Children = append(node.Children, &model.LawNode{
				Anchor: fmt.Sprintf("前0/文%d", directIndex), Row: ctx.row, Kind: "sentence", Text: textOf(c),
			})
		}
	}
	*out = append(*out, node)
}

func walkContainer(n *xnode, ctx *walkCtx, out *[]*model.LawNode) {
	kindMap := map[string]string{
		"Part": "part", "Chapter": "chapter", "Section": "section",
		"Subsection": "subsection", "Division": "division",
	}
	if kind, ok := kindMap[n.Name]; ok {
		if title := child(n, n.Name+"Title"); title != nil {
			if txt := textOf(title); txt != "" {
				ctx.row++
				*out = append(*out, &model.LawNode{
					Anchor: fmt.Sprintf("%s/%d", n.Name, ctx.row), Row: ctx.row, Kind: kind, Text: txt,
				})
			}
		}
	}
	for _, c := range n.Children {
		switch c.Name {
		case "Part", "Chapter", "Section", "Subsection", "Division":
			walkContainer(c, ctx, out)
		case "Article":
			walkArticle(c, ctx, out)
		case "SupplProvisionLabel":
			if txt := textOf(c); txt != "" {
				ctx.row++
				*out = append(*out, &model.LawNode{
					Anchor: fmt.Sprintf("附則ラベル/%d", ctx.row), Row: ctx.row, Kind: "text", Text: txt,
				})
			}
		}
	}
}

func walkArticle(n *xnode, ctx *walkCtx, out *[]*model.LawNode) {
	num := strings.ReplaceAll(n.Attr["Num"], ":", "_")
	baseAnchor := "条" + num
	ctx.row++
	article := &model.LawNode{Anchor: baseAnchor, Row: ctx.row, Kind: "article", Text: ""}
	if caption := child(n, "ArticleCaption"); caption != nil {
		if txt := textOf(caption); txt != "" {
			article.Children = append(article.Children, &model.LawNode{
				Anchor: baseAnchor + "/見出し", Row: ctx.row, Kind: "articleCaption", Text: txt,
			})
		}
	}
	if title := child(n, "ArticleTitle"); title != nil {
		if txt := textOf(title); txt != "" {
			article.Children = append(article.Children, &model.LawNode{
				Anchor: baseAnchor + "/頭", Row: ctx.row, Kind: "articleTitle", Text: txt,
			})
		}
	}
	paraIdx := 0
	for _, c := range n.Children {
		if c.Name == "Paragraph" {
			paraIdx++
			walkParagraph(c, ctx, baseAnchor, paraIdx, &article.Children)
		}
	}
	*out = append(*out, article)
}

func walkParagraph(n *xnode, ctx *walkCtx, parentAnchor string, paragraphIdx int, out *[]*model.LawNode) {
	paraAnchor := fmt.Sprintf("%s/項%d", parentAnchor, paragraphIdx)
	ctx.row++
	para := &model.LawNode{Anchor: paraAnchor, Row: ctx.row, Kind: "paragraph", Text: ""}
	itemIdx, sentenceIdx := 0, 0
	for _, c := range n.Children {
		switch c.Name {
		case "ParagraphNum":
			if txt := textOf(c); txt != "" {
				para.Children = append(para.Children, &model.LawNode{
					Anchor: paraAnchor + "/番号", Row: ctx.row, Kind: "paragraphNum", Text: txt,
				})
			}
		case "ParagraphSentence":
			for _, s := range c.Children {
				if s.Name == "Sentence" {
					sentenceIdx++
					ctx.row++
					para.Children = append(para.Children, &model.LawNode{
						Anchor: fmt.Sprintf("%s/文%d", paraAnchor, sentenceIdx), Row: ctx.row, Kind: "sentence", Text: textOf(s),
					})
				}
			}
		case "Sentence":
			sentenceIdx++
			ctx.row++
			para.Children = append(para.Children, &model.LawNode{
				Anchor: fmt.Sprintf("%s/文%d", paraAnchor, sentenceIdx), Row: ctx.row, Kind: "sentence", Text: textOf(c),
			})
		case "Item":
			itemIdx++
			walkItem(c, ctx, paraAnchor, itemIdx, &para.Children)
		}
	}
	*out = append(*out, para)
}

func walkItem(n *xnode, ctx *walkCtx, parentAnchor string, itemIdx int, out *[]*model.LawNode) {
	itemAnchor := fmt.Sprintf("%s/号%d", parentAnchor, itemIdx)
	ctx.row++
	item := &model.LawNode{Anchor: itemAnchor, Row: ctx.row, Kind: "item", Text: ""}
	sentenceIdx, subIdx := 0, 0
	for _, c := range n.Children {
		switch c.Name {
		case "ItemTitle":
			if txt := textOf(c); txt != "" {
				item.Children = append(item.Children, &model.LawNode{
					Anchor: itemAnchor + "/番号", Row: ctx.row, Kind: "itemTitle", Text: txt,
				})
			}
		case "ItemSentence":
			for _, s := range c.Children {
				switch s.Name {
				case "Sentence":
					sentenceIdx++
					ctx.row++
					item.Children = append(item.Children, &model.LawNode{
						Anchor: fmt.Sprintf("%s/文%d", itemAnchor, sentenceIdx), Row: ctx.row, Kind: "itemSentence", Text: textOf(s),
					})
				case "Column":
					for _, cc := range s.Children {
						if cc.Name == "Sentence" {
							sentenceIdx++
							ctx.row++
							item.Children = append(item.Children, &model.LawNode{
								Anchor: fmt.Sprintf("%s/文%d", itemAnchor, sentenceIdx), Row: ctx.row, Kind: "itemColumn", Text: textOf(cc),
							})
						}
					}
				}
			}
		case "Subitem1", "Subitem2", "Subitem3", "Subitem4":
			subIdx++
			subAnchor := fmt.Sprintf("%s/小%d", itemAnchor, subIdx)
			ctx.row++
			sub := &model.LawNode{Anchor: subAnchor, Row: ctx.row, Kind: "item", Text: ""}
			for _, sc := range c.Children {
				if strings.HasSuffix(sc.Name, "Title") {
					if txt := textOf(sc); txt != "" {
						sub.Children = append(sub.Children, &model.LawNode{
							Anchor: subAnchor + "/番号", Row: ctx.row, Kind: "itemTitle", Text: txt,
						})
					}
				} else if strings.HasSuffix(sc.Name, "Sentence") {
					si := 0
					for _, s := range sc.Children {
						switch s.Name {
						case "Sentence":
							si++
							ctx.row++
							sub.Children = append(sub.Children, &model.LawNode{
								Anchor: fmt.Sprintf("%s/文%d", subAnchor, si), Row: ctx.row, Kind: "itemSentence", Text: textOf(s),
							})
						case "Column":
							for _, cc := range s.Children {
								if cc.Name == "Sentence" {
									si++
									ctx.row++
									sub.Children = append(sub.Children, &model.LawNode{
										Anchor: fmt.Sprintf("%s/文%d", subAnchor, si), Row: ctx.row, Kind: "itemColumn", Text: textOf(cc),
									})
								}
							}
						}
					}
				}
			}
			item.Children = append(item.Children, sub)
		}
	}
	*out = append(*out, item)
}
