import { catalogRoutes } from '@soukly/feature-catalog';
import { routes } from './routes';

describe('exposed routes', () => {
  it('are the routes of @soukly/feature-catalog, the ones the mobile app bundles', () => {
    expect(routes).toBe(catalogRoutes);
  });
});
