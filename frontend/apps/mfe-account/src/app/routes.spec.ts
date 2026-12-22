import { accountRoutes } from '@soukly/feature-account';
import { routes } from './routes';

describe('exposed routes', () => {
  it('are the routes of @soukly/feature-account, the ones the mobile app bundles', () => {
    expect(routes).toBe(accountRoutes);
  });
});
