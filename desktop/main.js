// Windows desktop app: the same page as the web and Android versions, in its own window.
const { app, BrowserWindow, Menu, shell } = require('electron');
const path = require('path');
const { autoUpdater } = require('electron-updater');

app.setAppUserModelId('io.github.cabinetdesk.nightcord'); // needed for Windows notifications
if (!app.requestSingleInstanceLock()) app.quit();

let win = null;
function createWindow() {
  win = new BrowserWindow({
    width: 1280, height: 860, minWidth: 420, minHeight: 600,
    backgroundColor: '#1b1726', title: 'Nightcord Pomodoro',
    icon: path.join(__dirname, 'www', 'icon.png'),
    autoHideMenuBar: true,
    webPreferences: { contextIsolation: true, sandbox: true, backgroundThrottling: false }
  });
  Menu.setApplicationMenu(null);
  win.loadFile(path.join(__dirname, 'www', 'index.html'));
  // links open in the normal browser; the window itself never leaves the app's own files
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (url.startsWith('https://')) shell.openExternal(url);
    return { action: 'deny' };
  });
  win.webContents.on('will-navigate', (e, url) => { if (!url.startsWith('file://')) e.preventDefault(); });
  win.webContents.session.setPermissionRequestHandler((_wc, perm, cb) => cb(perm === 'notifications' || perm === 'screen-wake-lock'));
  win.on('closed', () => { win = null; });
}

app.on('second-instance', () => {
  if (!win) return;
  if (win.isMinimized()) win.restore();
  win.focus();
});

function checkUpdates() {
  // downloads new versions from GitHub in the background and installs them when the app closes
  autoUpdater.checkForUpdatesAndNotify().catch(() => {});
}

app.whenReady().then(() => {
  createWindow();
  if (app.isPackaged) {
    checkUpdates();
    setInterval(checkUpdates, 6 * 60 * 60 * 1000);
  }
});
app.on('window-all-closed', () => app.quit());
