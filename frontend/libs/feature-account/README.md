# @soukly/feature-account

Pages and routes of the account area (AUTH): registration, login, password reset, profile, my listings, social networks, notifications, messages (CHAT-04: inbox and conversations under `messages` and `messages/:id`), as an Nx buildable library (MOB-02). Two apps use the same `accountRoutes`:

- `apps/mfe-account` exposes them to the shell through Native Federation as `./routes` (web site);
- the mobile app bundles them directly, without federation.

The `account` translation scope lives in `i18n/account/{fr,ar,en}.json`. The wrapping route loads it with `provideI18nScope('account', import.meta.url)`, so the files are fetched next to the chunk that holds the pages: each app copies `libs/feature-account/i18n` to its `i18n/` output (`assets` in its `project.json`).

Components keep the `app-` selector prefix. The library is not a Native Federation singleton: it is bundled into its remote only.

```bash
cd frontend
pnpm nx test feature-account
pnpm nx lint feature-account
pnpm nx i18n-check feature-account   # same keys in fr, ar and en
```
