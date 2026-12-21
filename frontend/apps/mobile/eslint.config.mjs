import nx from '@nx/eslint-plugin';
import baseConfig from '../../eslint.config.mjs';
import rtlConfig from '../../libs/ui/eslint.rtl.mjs';

export default [
  // Native projects: Capacitor copies the built bundle into them.
  { ignores: ['**/android/**', '**/ios/**'] },
  ...nx.configs['flat/angular'],
  ...nx.configs['flat/angular-template'],
  ...baseConfig,
  ...rtlConfig,
  {
    files: ['**/*.ts'],
    rules: {
      '@angular-eslint/directive-selector': [
        'error',
        {
          type: 'attribute',
          prefix: 'app',
          style: 'camelCase',
        },
      ],
      '@angular-eslint/component-selector': [
        'error',
        {
          type: 'element',
          prefix: 'app',
          style: 'kebab-case',
        },
      ],
    },
  },
  {
    files: ['**/*.html'],
    // Override or add rules here
    rules: {},
  },
];
