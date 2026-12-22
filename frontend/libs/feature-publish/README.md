# @soukly/feature-publish

Pages and routes of the publish form (ANN-04), edit page (ANN-05) and share choice (SOC-03), as an Nx buildable library (MOB-02). Two apps use the same `publishRoutes`:

- `apps/mfe-publish` exposes them to the shell through Native Federation as `./routes` (web site);
- the mobile app bundles them directly, without federation.

The `publish` translation scope lives in `i18n/publish/{fr,ar,en}.json`. The wrapping route loads it with `provideI18nScope('publish', import.meta.url)`, so the files are fetched next to the chunk that holds the pages: each app copies `libs/feature-publish/i18n` to its `i18n/` output (`assets` in its `project.json`).

Components keep the `app-` selector prefix. The library is not a Native Federation singleton: it is bundled into its remote only.

```bash
cd frontend
pnpm nx test feature-publish
pnpm nx lint feature-publish
pnpm nx i18n-check feature-publish   # same keys in fr, ar and en
```
