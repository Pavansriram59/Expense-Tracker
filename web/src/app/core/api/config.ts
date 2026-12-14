import { environment } from '../../../environments/environment';

/** Calls stay on the configured same-origin reverse proxy. */
export const apiRoot = environment.apiRoot;
export const browserHeaders = { 'X-Canopy-Session': '1' };
