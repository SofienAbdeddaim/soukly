# @soukly/feature-catalog

Pages and routes of the home page, search results (CATA-02) and listing page (CATA-03, with "Send a message" and its sheet from CHAT-04), as an Nx buildable library (MOB-02). Two apps use the same `catalogRoutes`:

- `apps/mfe-catalog` exposes them to the shell through Native Federation as `./routes` (web site);
- the mobile app bundles them directly, without federation.

The `catalog` translation scope lives in `i18n/catalog/{fr,ar,en}.json`. The wrapping route loads it with `provideI18nScope('catalog', import.meta.url)`, so the files are fetched next to the chunk that holds the pages: each app copies `libs/feature-catalog/i18n` to its `i18n/` output (`assets` in its `project.json`).

Components keep the `app-` selector prefix. The library is not a Native Federation singleton: it is bundled into its remote only.

```bash
cd frontend
pnpm nx test feature-catalog
pnpm nx lint feature-catalog
pnpm nx i18n-check feature-catalog   # same keys in fr, ar and en
```
