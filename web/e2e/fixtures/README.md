# E2E fixtures

`kenpo-body.json`, `kaisha-body.json`, and `minpo-body.json` are golden
outputs from the original Node parser, kept so the web renderer is driven by
real e-Gov shapes.

The Go parser is checked against the same JSON in
`server/internal/egov/parse_test.go`. If the parser changes intentionally,
update the Go test and regenerate these fixtures together; do not hand-edit
them.
