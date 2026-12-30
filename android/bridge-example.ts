/**
 * For the web team: copy this into apps/web/src and import the bridge type from '@sticker/engine'.
 * Works only inside the Android app; everywhere else inApp() is false.
 */
import type { StickerAppBridge } from '../packages/engine/src/types';

declare global { interface Window { StickerApp?: StickerAppBridge } }
export interface AppSticker { /** WebP 512x512, at most 100 KB still or 500 KB moving */ blob: Blob; /** 1 to 3 */ emojis: string[]; alt: string }
export interface AppPack { /** A-Z a-z 0-9 _ - only, at most 64. The same id again updates that pack. */ id: string; name: string; publisher: string; animated: boolean; /** PNG 96x96, at most 50 KB */ tray: Blob; /** 3 to 30, all still or all moving */ stickers: AppSticker[] }
export interface AppAnswer { packId: string; state: 'added' | 'cancelled' | 'no-whatsapp' | 'error'; /** plain words, ready to show */ message?: string }

export const inApp = (): boolean => !!window.StickerApp;

const base64 = (b: Blob): Promise<string> => new Promise((ok, no) => {
  const r = new FileReader();
  r.onload = () => { const s = r.result as string; ok(s.slice(s.indexOf(',') + 1)); };
  r.onerror = () => no(r.error);
  r.readAsDataURL(b);
});

let busy = false;
/** Opens WhatsApp's own "Add to WhatsApp" question. Resolves when the user has answered it, so show no spinner with a time limit. */
export async function addToWhatsApp(p: AppPack): Promise<AppAnswer> {
  const app = window.StickerApp;
  if (!app) throw new Error('not in the app');
  if (busy) return { packId: p.id, state: 'error', message: 'A pack is on its way already.' };
  busy = true;
  try {
    app.beginPack(JSON.stringify({ id: p.id, name: p.name, publisher: p.publisher, animated: p.animated, count: p.stickers.length }));
    app.addFile(p.id, 'tray.png', await base64(p.tray), '', ''); // this exact name makes it the pack's picture
    for (const [i, s] of p.stickers.entries()) app.addFile(p.id, `${i + 1}.webp`, await base64(s.blob), s.emojis.join(','), s.alt);
    return await new Promise<AppAnswer>((ok) => {
      const hear = (e: Event) => {
        const answer = (e as CustomEvent<AppAnswer>).detail;
        if (answer.packId !== p.id) return;
        window.removeEventListener('stickerapp', hear); ok(answer);
      };
      window.addEventListener('stickerapp', hear);
      app.commitPack(p.id); // exactly one event follows every commit
    });
  } finally { busy = false; }
}
