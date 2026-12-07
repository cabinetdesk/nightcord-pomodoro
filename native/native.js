// Native bridge for the Android app. Bundled into www/native.js by scripts/build.mjs.
// The page only talks to window.NC, so the same page still works on the web without it.
import { Capacitor, registerPlugin } from '@capacitor/core';
import { LocalNotifications } from '@capacitor/local-notifications';
import { Haptics, ImpactStyle } from '@capacitor/haptics';
import { App } from '@capacitor/app';
import { Browser } from '@capacitor/browser';
import { Filesystem, Directory, Encoding } from '@capacitor/filesystem';
import { Share } from '@capacitor/share';
import { StatusBar, Style } from '@capacitor/status-bar';

const NcNative = registerPlugin('NcNative');
const REPO = 'cabinetdesk/nightcord-pomodoro';
const VERSION = '__NC_VERSION__';

if (Capacitor.isNativePlatform()) {
  let chans = false;
  async function channels() {
    if (chans) return;
    chans = true;
    try {
      await LocalNotifications.createChannel({ id: 'nc-vib', name: 'Timer and messages', description: 'When a session ends, and messages from the call', importance: 4, vibration: true, visibility: 1 });
      await LocalNotifications.createChannel({ id: 'nc-quiet', name: 'Timer and messages (no vibration)', description: 'Same, without vibration', importance: 4, vibration: false, visibility: 1 });
    } catch (e) { chans = false; }
  }

  const NC = {
    native: true,
    version: VERSION,
    async permit() {
      try {
        await channels();
        let p = await LocalNotifications.checkPermissions();
        if (p.display !== 'granted') p = await LocalNotifications.requestPermissions();
        return p.display === 'granted';
      } catch (e) { return false; }
    },
    // id 1 = end of the current session, id 2 = a message while you're away
    async schedule(id, at, title, body, vib) {
      try {
        await channels();
        await LocalNotifications.cancel({ notifications: [{ id }] });
        if (at <= Date.now() + 1000) return;
        await LocalNotifications.schedule({ notifications: [{
          id, title, body, channelId: vib ? 'nc-vib' : 'nc-quiet',
          schedule: { at: new Date(at), allowWhileIdle: true },
          smallIcon: 'ic_stat_nc', iconColor: '#8888cc', autoCancel: true
        }] });
      } catch (e) {}
    },
    async cancel(ids, delivered) {
      const n = ids.map(id => ({ id }));
      try { await LocalNotifications.cancel({ notifications: n }); } catch (e) {}
      if (delivered) try { await LocalNotifications.removeDeliveredNotifications({ notifications: n }); } catch (e) {}
    },
    // ongoing countdown notification: state is 'run', 'pause' or 'off'
    timer(o) { try { return NcNative.timer(o).catch(() => {}); } catch (e) {} },
    widget(o) { try { return NcNative.widget({ s: JSON.stringify(o) }).catch(() => {}); } catch (e) {} },
    async takeAction() { try { return (await NcNative.takeAction()).action || null; } catch (e) { return null; } },
    setDeaf(on) { try { return NcNative.setDeaf({ deaf: !!on }).catch(() => {}); } catch (e) {} },
    async getDeaf() { try { return !!(await NcNative.getDeaf()).deaf; } catch (e) { return null; } },
    chat(o) { try { return NcNative.chat(o).catch(() => {}); } catch (e) {} },
    async liveStatus() { try { return await NcNative.liveStatus(); } catch (e) { return { supported: false, allowed: false }; } },
    openLiveSettings() { try { return NcNative.openLiveSettings().catch(() => {}); } catch (e) {} },
    keepAwake(on) { try { return NcNative.keepAwake({ on }).catch(() => {}); } catch (e) {} },
    clearChat() { try { return NcNative.clearChat().catch(() => {}); } catch (e) {} },
    tap() { try { Haptics.impact({ style: ImpactStyle.Light }); } catch (e) {} },
    vibrate(ms) { try { Haptics.vibrate({ duration: ms }); } catch (e) {} },
    async saveFile(name, text) {
      const r = await Filesystem.writeFile({ path: name, data: text, directory: Directory.Cache, encoding: Encoding.UTF8 });
      await Share.share({ title: 'Nightcord Pomodoro backup', files: [r.uri] });
    },
    open(url) { return Browser.open({ url }); },
    // Looks for a newer release on GitHub. Resolves to {version, url} or null.
    async checkUpdate() {
      try {
        const r = await fetch('https://api.github.com/repos/' + REPO + '/releases/latest', { headers: { Accept: 'application/vnd.github+json' }, cache: 'no-store' });
        if (!r.ok) return null;
        const j = await r.json();
        const v = String(j.tag_name || '').replace(/^v/, '');
        const a = (j.assets || []).find(x => /\.apk$/.test(x.name));
        if (!a || !newer(v, VERSION)) return null;
        return { version: v, url: a.browser_download_url, notes: j.body || '' };
      } catch (e) { return null; }
    }
  };
  function newer(a, b) {
    const x = a.split('.').map(Number), y = b.split('.').map(Number);
    for (let i = 0; i < Math.max(x.length, y.length); i++) {
      const p = x[i] || 0, q = y[i] || 0;
      if (p !== q) return p > q;
    }
    return false;
  }
  window.NC = NC;
  try { NcNative.addListener('timerAction', e => { if (window.NCaction) window.NCaction(e.action); }); } catch (e) {}

  App.addListener('backButton', () => {
    if (window.NCback && window.NCback()) return;
    App.minimizeApp(); // keep the timer alive instead of closing the app
  });
  App.addListener('appStateChange', s => { if (window.NCstate) window.NCstate(s.isActive); });
  try { StatusBar.setStyle({ style: Style.Dark }); StatusBar.setBackgroundColor({ color: '#1b1726' }); } catch (e) {}
  document.documentElement.classList.add('native');
}
