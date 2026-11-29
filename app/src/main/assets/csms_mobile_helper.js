(function () {
  'use strict';
  if (window.__CSMS_HELPER_LOADED__) return;
  window.__CSMS_HELPER_LOADED__ = true;

  const hasBridge = () => typeof window.AndroidBridge === 'object' && window.AndroidBridge !== null;

  // Clipboard fallback + readClipboard bridge
  (function patchClipboard() {
    const origWrite = navigator.clipboard && navigator.clipboard.writeText
      ? navigator.clipboard.writeText.bind(navigator.clipboard)
      : null;
    const origRead = navigator.clipboard && navigator.clipboard.readText
      ? navigator.clipboard.readText.bind(navigator.clipboard)
      : null;
    if (navigator.clipboard) {
      try {
        navigator.clipboard.writeText = text => {
          if (hasBridge() && typeof window.AndroidBridge.copyToClipboard === 'function') {
            window.AndroidBridge.copyToClipboard(String(text || ''));
            return Promise.resolve();
          }
          return origWrite ? origWrite(text) : Promise.reject(new Error('Clipboard unavailable'));
        };
        navigator.clipboard.readText = () => {
          if (hasBridge() && typeof window.AndroidBridge.readClipboard === 'function') {
            return Promise.resolve(String(window.AndroidBridge.readClipboard() || ''));
          }
          return origRead ? origRead() : Promise.resolve('');
        };
      } catch (e) {}
    }
  })();

  // Allow copy, paste, text selection, and context menu everywhere
  ['copy', 'cut', 'paste', 'selectstart', 'contextmenu'].forEach(evt => {
    document.addEventListener(evt, e => { e.stopPropagation(); }, false);
  });

  // Intercept blob:/data: log or CSV downloads -> Android Downloads/CristalinaNOC
  const blobRegistry = new Map();
  if (URL && URL.createObjectURL) {
    const origCreate = URL.createObjectURL.bind(URL);
    URL.createObjectURL = function (obj) {
      const url = origCreate(obj);
      if (obj instanceof Blob) blobRegistry.set(url, obj);
      return url;
    };
  }
  const sendBlob = (blob, filename, fallbackMime) => {
    if (!hasBridge() || typeof window.AndroidBridge.saveBase64File !== 'function') return false;
    const reader = new FileReader();
    reader.onloadend = () => {
      const res = String(reader.result || '');
      const idx = res.indexOf(',');
      const b64 = idx >= 0 ? res.slice(idx + 1) : res;
      window.AndroidBridge.saveBase64File(b64, filename || ('csms_logs_' + Date.now()), blob.type || fallbackMime || 'application/octet-stream');
    };
    reader.readAsDataURL(blob);
    return true;
  };
  document.addEventListener('click', e => {
    const a = e.target && e.target.closest ? e.target.closest('a[download], a[href^="blob:"], a[href^="data:"]') : null;
    if (!a) return;
    const href = a.getAttribute('href') || '';
    const fname = a.getAttribute('download') || ('csms_export_' + Date.now());
    if (href.startsWith('blob:')) {
      const b = blobRegistry.get(href);
      if (b && sendBlob(b, fname, b.type)) {
        e.preventDefault(); e.stopPropagation(); return;
      }
      if (hasBridge()) {
        e.preventDefault(); e.stopPropagation();
        fetch(href).then(r => r.blob()).then(blob => sendBlob(blob, fname, blob.type)).catch(() => {});
      }
    } else if (href.startsWith('data:') && hasBridge()) {
      e.preventDefault(); e.stopPropagation();
      const comma = href.indexOf(',');
      const header = href.slice(5, comma);
      const mime = header.split(';')[0] || 'application/octet-stream';
      const dataPart = href.slice(comma + 1);
      const b64 = header.includes(';base64') ? dataPart : btoa(unescape(encodeURIComponent(decodeURIComponent(dataPart))));
      window.AndroidBridge.saveBase64File(b64, fname, mime);
    }
  }, true);

  if (!document.getElementById('csms-mobile-style')) {
    const st = document.createElement('style');
    st.id = 'csms-mobile-style';
    st.textContent = `
      *, *::before, *::after {
        -webkit-user-select: text !important;
        user-select: text !important;
        -webkit-touch-callout: default !important;
      }
      body.csms-mobile-mode { overflow-x: hidden; }
      body.csms-mobile-mode .MuiDrawer-paper,
      body.csms-mobile-mode [role="dialog"] {
        max-width: 100vw !important;
      }
      body.csms-mobile-mode table,
      body.csms-mobile-mode .MuiTableContainer-root {
        -webkit-overflow-scrolling: touch;
      }
    `;
    document.head.appendChild(st);
  }

  window.__CSMS_HELPER__ = {
    setViewMode(isDesktop) {
      const desk = !!isDesktop;
      document.body.classList.toggle('csms-desktop-mode', desk);
      document.body.classList.toggle('csms-mobile-mode', !desk);
      let vp = document.querySelector('meta[name="viewport"]');
      if (!vp) {
        vp = document.createElement('meta');
        vp.name = 'viewport';
        document.head.appendChild(vp);
      }
      vp.content = desk
        ? 'width=1280, initial-scale=0.35, minimum-scale=0.2, maximum-scale=5.0, user-scalable=yes'
        : 'width=device-width, initial-scale=1.0, maximum-scale=4.0, user-scalable=yes';
      setTimeout(() => window.dispatchEvent(new Event('resize')), 120);
    },
    searchCharger(query) {
      const q = String(query || '').trim();
      if (!q) return false;
      const inputs = [...document.querySelectorAll('input')].filter(el =>
        el.type !== 'hidden' && el.type !== 'checkbox' && el.type !== 'radio' && el.getClientRects().length
      );
      const target =
        inputs.find(i => /search|charger|cin|station|name|id/i.test((i.placeholder || '') + ' ' + (i.name || '') + ' ' + (i.getAttribute('aria-label') || ''))) ||
        inputs[0];
      if (!target) return false;
      const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
      setter.call(target, q);
      target.dispatchEvent(new Event('input', { bubbles: true }));
      target.dispatchEvent(new Event('change', { bubbles: true }));
      target.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true }));
      target.focus();
      return true;
    },
    copySelectionOrInfo() {
      const sel = (window.getSelection && window.getSelection().toString().trim()) || '';
      const active = document.activeElement;
      const val = active && typeof active.value === 'string' && active.selectionStart !== active.selectionEnd
        ? active.value.slice(active.selectionStart, active.selectionEnd)
        : (active && typeof active.value === 'string' ? active.value.trim() : '');
      const text = sel || val || location.href;
      if (hasBridge() && typeof window.AndroidBridge.copyToClipboard === 'function') {
        window.AndroidBridge.copyToClipboard(text);
      }
      return text;
    },
    pasteText(text) {
      const el = document.activeElement;
      if (!el || (el.tagName !== 'INPUT' && el.tagName !== 'TEXTAREA' && !el.isContentEditable)) return false;
      const str = String(text || '');
      if (el.isContentEditable) {
        document.execCommand && document.execCommand('insertText', false, str);
        return true;
      }
      const proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
      const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;
      const start = el.selectionStart ?? el.value.length;
      const end = el.selectionEnd ?? el.value.length;
      const next = el.value.slice(0, start) + str + el.value.slice(end);
      if (setter) setter.call(el, next);
      else el.value = next;
      el.dispatchEvent(new Event('input', { bubbles: true }));
      el.dispatchEvent(new Event('change', { bubbles: true }));
      return true;
    }
  };
})();
