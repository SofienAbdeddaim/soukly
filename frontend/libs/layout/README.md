# @soukly/layout

App chrome shared by the shell and the mobile app (MOB-02): `Header` (with the language switcher and the member menu), `Footer`, `BottomNav` (mobile bar) and `SkipLink`. Components keep the `app-` selector prefix they had in the shell.

It also holds the **root translations** (`i18n/{fr,ar,en}.json`: header, footer, generic errors). They are not compiled into the library: each app copies the folder to its `i18n/` output (`assets` in its `project.json`), where `provideI18n()` loads them.

```bash
cd frontend
pnpm nx test layout
pnpm nx lint layout
pnpm nx i18n-check layout   # same keys in fr, ar and en
```

Unit tests that need the real root translations use `rootI18nTesting()` from `@soukly/layout/testing` (`testing/index.ts`, outside the library build).

Not shared through Native Federation: the shell bundles it, the remotes never import it.
