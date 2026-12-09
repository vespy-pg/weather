const STORAGE_KEY = 'weather.dismissed-alerts.v1';

export function alertKey(alert) {
  if (!alert) return null;
  return JSON.stringify(alert.id
    ? [alert.source || '', alert.id]
    : [alert.source || '', alert.event || '', alert.onset || '', alert.expires || '', alert.headline || '', alert.description || '']);
}

export function createAlertState(storage = () => window.localStorage) {
  const dismissed = new Set();
  let expandedKey = null;
  function readDismissed() {
    try {
      const keys = JSON.parse(storage().getItem(STORAGE_KEY) || '[]');
      if (Array.isArray(keys)) keys.filter(key => typeof key === 'string').forEach(key => dismissed.add(key));
    } catch {}
  }
  return {
    view(alert, enabled = true) {
      const key = alertKey(alert);
      if (!enabled || !key) return 'hidden';
      readDismissed();
      return key !== expandedKey && dismissed.has(key) ? 'collapsed' : 'expanded';
    },
    dismiss(alert) {
      const key = alertKey(alert);
      if (!key) return;
      readDismissed();
      dismissed.add(key);
      expandedKey = null;
      try { storage().setItem(STORAGE_KEY, JSON.stringify([...dismissed])); } catch {}
    },
    expand(alert) {
      expandedKey = alertKey(alert);
    }
  };
}
