/**
 * Module exposed to the shell as "./routes" (federation.config.mjs). The pages live in
 * @soukly/feature-account, so that the mobile app (MOB-02) bundles the same routes without federation.
 */
export { accountRoutes as routes } from '@soukly/feature-account';
