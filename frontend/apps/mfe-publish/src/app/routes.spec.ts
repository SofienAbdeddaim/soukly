import { publishRoutes } from '@soukly/feature-publish';
import { routes } from './routes';

describe('exposed routes', () => {
  it('are the routes of @soukly/feature-publish, the ones the mobile app bundles', () => {
    expect(routes).toBe(publishRoutes);
  });
});
