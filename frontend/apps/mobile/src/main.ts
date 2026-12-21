import { bootstrapApplication } from '@angular/platform-browser';
import { App } from './app/app';
import { createAppConfig } from './app/app.config';
import { loadMobileConfig } from './app/config/mobile-config';

// The address of the web site is read from the bundled app-config.json before Angular starts.
loadMobileConfig()
  .then((config) => bootstrapApplication(App, createAppConfig(config)))
  .catch((error: unknown) => console.error(error));
