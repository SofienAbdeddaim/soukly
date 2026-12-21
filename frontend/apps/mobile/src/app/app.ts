import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { BottomNav, Footer, Header, SkipLink } from '@soukly/layout';

/**
 * Layout of the app, the same as the web site (@soukly/layout), edge to edge: an indigo band
 * under the status bar and room for the home indicator under the bottom bar.
 */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, SkipLink, Header, Footer, BottomNav],
  template: `
    <div class="status-bar-band bg-brand" aria-hidden="true"></div>
    <div class="app-frame flex min-h-dvh flex-col md:pb-0">
      <app-skip-link />
      <app-header />
      <main id="main-content" tabindex="-1" class="flex-1 outline-none">
        <router-outlet />
      </main>
      <app-footer />
      <app-bottom-nav />
    </div>
  `,
  styles: `
    .status-bar-band {
      position: fixed;
      inset-block-start: 0;
      inset-inline: 0;
      z-index: 20;
      block-size: env(safe-area-inset-top);
    }

    .app-frame {
      padding-block-start: env(safe-area-inset-top);
      padding-block-end: calc(4rem + env(safe-area-inset-bottom));
    }

    @media (min-width: 768px) {
      .app-frame {
        padding-block-end: env(safe-area-inset-bottom);
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App {}
