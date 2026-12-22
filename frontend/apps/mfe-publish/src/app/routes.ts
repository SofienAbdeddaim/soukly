/**
 * Module exposed to the shell as "./routes" (federation.config.mjs). The pages live in
 * @soukly/feature-publish, so that the mobile app (MOB-02) bundles the same routes without federation.
 */
export { publishRoutes as routes } from '@soukly/feature-publish';
