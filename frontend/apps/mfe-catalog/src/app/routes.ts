/**
 * Module exposed to the shell as "./routes" (federation.config.mjs). The pages live in
 * @soukly/feature-catalog, so that the mobile app (MOB-02) bundles the same routes without federation.
 */
export { catalogRoutes as routes } from '@soukly/feature-catalog';
