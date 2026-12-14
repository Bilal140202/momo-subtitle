# Merge note: two commits fix the same "0 min" media total

**Keep one.** Both change how the Home media figure is computed and labelled.

- `c18a36d` on `fix/gate-ui`: sums first and says `<1 min` for anything above
  zero under a minute. The same commit also fixes the stat line reading
  "1 projects" under a pill that already said "1 project".
- `99f1c83` on the app-feature side: "feat(studio): nudge a line earlier or later,
  and stop flooring the media total". Same media behaviour, and it carries the
  studio nudge feature with it.

They were written the same evening without seeing each other. The merge should
take one media-total implementation and keep `c18a36d`'s pluralisation fix, which
`99f1c83` does not have.
