// ==UserScript==
// @name         Statiq NOC Suite for Cristalina
// @namespace    statiq-noc
// @version      5.2-mobile-fast
// @description  Fast mobile-first & desktop Statiq NOC Suite with smart cards, silent scans, zero stray popups, and Android native bridges
// ==/UserScript==

(function () {
  'use strict';
  if (window.__NQ5__) return;
  window.__NQ5__ = true;

  // Isolate #nq-fsr-modal from MUI Modal/Drawer FocusTrap stealing focus during editing
  ['focusin', 'focusout', 'focus', 'blur'].forEach(evt => {
    window.addEventListener(evt, e => {
      const t = e.target;
      if (t && t.closest && (t.closest('#nq-fsr-modal') || t.closest('#nq-fsr-sig-modal'))) {
        e.stopImmediatePropagation();
      }
    }, true);
  });

  /* =====================================================================
     0. ANDROID BRIDGE HOOKS (Download, Clipboard, Notification, Viewport)
     ===================================================================== */
  const hasBridge = () => typeof window.AndroidBridge === 'object' && window.AndroidBridge !== null;

  (function patchClipboard() {
    const origWrite = navigator.clipboard && navigator.clipboard.writeText
      ? navigator.clipboard.writeText.bind(navigator.clipboard)
      : null;
    const writeViaBridge = text => {
      if (hasBridge() && typeof window.AndroidBridge.copyToClipboard === 'function') {
        window.AndroidBridge.copyToClipboard(String(text || ''));
        return Promise.resolve();
      }
      return origWrite ? origWrite(text) : Promise.reject(new Error('Clipboard unavailable'));
    };
    if (!navigator.clipboard) {
      try {
        Object.defineProperty(navigator, 'clipboard', {
          value: { writeText: writeViaBridge },
          configurable: true
        });
      } catch (e) {}
    } else {
      try {
        navigator.clipboard.writeText = text => {
          if (hasBridge() && typeof window.AndroidBridge.copyToClipboard === 'function') {
            window.AndroidBridge.copyToClipboard(String(text || ''));
            return Promise.resolve();
          }
          return origWrite ? origWrite(text) : Promise.reject(new Error('Clipboard unavailable'));
        };
      } catch (e) {}
    }
  })();

  (function patchWebNotifications() {
    if (!hasBridge() || typeof window.AndroidBridge.showNotification !== 'function') return;
    const NativeNotif = window.Notification;
    function BridgedNotification(title, options) {
      const opts = options || {};
      const body = opts.body || '';
      const tag = opts.tag || '';
      try {
        window.AndroidBridge.showNotification(String(title || 'Cristalina NOC'), String(body), String(tag));
      } catch (e) {}
      if (NativeNotif && NativeNotif.permission === 'granted') {
        try { return new NativeNotif(title, opts); } catch (e) {}
      }
      this.title = title;
      this.body = body;
      this.close = function () {};
    }
    BridgedNotification.permission = 'granted';
    BridgedNotification.requestPermission = function (cb) {
      if (typeof cb === 'function') cb('granted');
      return Promise.resolve('granted');
    };
    try { window.Notification = BridgedNotification; } catch (e) {}
  })();

  const blobRegistry = new Map();
  (function patchBlobDownloads() {
    if (!URL || !URL.createObjectURL) return;
    const origCreate = URL.createObjectURL.bind(URL);
    const origRevoke = URL.revokeObjectURL ? URL.revokeObjectURL.bind(URL) : null;
    URL.createObjectURL = function (obj) {
      const url = origCreate(obj);
      if (obj instanceof Blob) blobRegistry.set(url, obj);
      return url;
    };
    if (origRevoke) {
      URL.revokeObjectURL = function (url) {
        setTimeout(() => blobRegistry.delete(url), 10000);
        return origRevoke(url);
      };
    }
    const sendBlobToAndroid = (blob, filename, fallbackMime) => {
      if (!hasBridge() || typeof window.AndroidBridge.saveBase64File !== 'function') return false;
      const reader = new FileReader();
      reader.onloadend = () => {
        const res = String(reader.result || '');
        const idx = res.indexOf(',');
        const b64 = idx >= 0 ? res.slice(idx + 1) : res;
        const mime = blob.type || fallbackMime || 'application/octet-stream';
        window.AndroidBridge.saveBase64File(b64, filename || ('cristalina_export_' + Date.now()), mime);
      };
      reader.readAsDataURL(blob);
      return true;
    };
    document.addEventListener('click', e => {
      const a = e.target && e.target.closest ? e.target.closest('a[download], a[href^="blob:"], a[href^="data:"]') : null;
      if (!a) return;
      const href = a.getAttribute('href') || '';
      const fname = a.getAttribute('download') || ('download_' + Date.now());
      if (href.startsWith('blob:')) {
        const b = blobRegistry.get(href);
        if (b && sendBlobToAndroid(b, fname, b.type)) {
          e.preventDefault();
          e.stopPropagation();
          return;
        }
        if (hasBridge() && typeof window.AndroidBridge.saveBase64File === 'function') {
          e.preventDefault();
          e.stopPropagation();
          fetch(href).then(r => r.blob()).then(blob => sendBlobToAndroid(blob, fname, blob.type)).catch(() => {});
        }
      } else if (href.startsWith('data:') && hasBridge() && typeof window.AndroidBridge.saveBase64File === 'function') {
        e.preventDefault();
        e.stopPropagation();
        const comma = href.indexOf(',');
        const header = href.slice(5, comma);
        const mime = (header.split(';')[0]) || 'application/octet-stream';
        const dataPart = href.slice(comma + 1);
        const b64 = header.includes(';base64') ? dataPart : btoa(unescape(encodeURIComponent(decodeURIComponent(dataPart))));
        window.AndroidBridge.saveBase64File(b64, fname, mime);
      }
    }, true);
  })();

  /* =====================================================================
     1. CONSTANTS & HELPERS
     ===================================================================== */
  const CACHE = 'nq4_cache', PREF = 'nq4_pref', VIEWKEY = 'nq4_view';
  const OPEN_ST = ['OPEN', 'IN_PROGRESS', 'UNDER_OBSERVATION'];
  const ST_LABEL = {
    OPEN: 'Open',
    IN_PROGRESS: 'In Progress',
    UNDER_OBSERVATION: 'Under Observation',
    RESOLVED: 'Resolved',
    DEFERRED: 'Deferred'
  };
  const MON = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  const C = {
    navy: '#101941', muted: '#64748B', light: '#94A3B8', orange: '#FC5735',
    red: '#E5484D', amber: '#E8A317', green: '#16A34A', blue: '#2563EB',
    purple: '#7C3AED', line: '#EEF0F4', bg: '#F7F8FA'
  };
  const sleep = ms => new Promise(r => setTimeout(r, ms));
  const esc = s => String(s == null ? '' : s).replace(/[&<>"]/g, c => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;'
  }[c]));
  const BLANK_SET = new Set(['', '-', '--', 'na', 'n/a', 'null', 'undefined', 'none']);
  const isBlank = v => BLANK_SET.has(String(v || '').trim().toLowerCase());
  const cell = v => isBlank(v) ? '' : String(v);
  const fmtD = d => d ? `${String(d.getDate()).padStart(2, '0')}-${MON[d.getMonth()]}-${d.getFullYear()}` : '';
  const today0 = () => { const d = new Date(); d.setHours(0, 0, 0, 0); return d.getTime(); };
  const onComplaints = () => /^\/complaints\/?$/i.test(location.pathname);
  const pretty = s => String(s || '').replace(/_/g, ' ').toLowerCase().replace(/\b\w/g, c => c.toUpperCase());
  const isMobileMode = () => {
    if (document.body.classList.contains('nq-desktop-mode')) return false;
    if (document.body.classList.contains('nq-mobile-mode')) return true;
    return window.innerWidth <= 820;
  };

  function rt(v, d = 0) {
    if (v == null || typeof v === 'boolean' || d > 14) return '';
    if (typeof v !== 'object') return String(v);
    if (Array.isArray(v)) return v.map(x => rt(x, d + 1)).join(' ');
    const p = v.props || {};
    let s = rt(p.children, d + 1);
    if (!s.trim()) {
      for (const k of ['statusId', 'label', 'title', 'value', 'text', 'date', 'name']) {
        if (p[k] != null && typeof p[k] !== 'function') {
          s = rt(p[k], d + 1);
          if (s.trim()) break;
        }
      }
    }
    return s.replace(/\s+/g, ' ').trim();
  }

  function statusOf(v) {
    try { const id = v.props.children.props.statusId; if (id) return id; } catch (e) {}
    const t = rt(v).toUpperCase().replace(/\s+/g, '_');
    return t || '?';
  }

  function parseDate(s) {
    s = String(s || '').trim();
    if (isBlank(s)) return null;
    let m;
    if ((m = s.match(/(\d{4})-(\d{1,2})-(\d{1,2})/))) return new Date(+m[1], m[2] - 1, +m[3]);
    if ((m = s.match(/(\d{1,2})[-\/](\d{1,2})[-\/](\d{4})/))) return new Date(+m[3], m[2] - 1, +m[1]);
    const d = new Date(s.replace(/\s+IST$/, ' GMT+0530'));
    return isNaN(d) ? null : d;
  }

  const CPO_RULES = [
    [/\bnia\b|noida international/, 'NIA'], [/eesl/, 'EESL'], [/mlcp/, 'MLCP'],
    [/hyundai/, 'Hyundai'], [/\butc\b/, 'UTC'], [/\bhub\b/, 'Hub'],
    [/\bkia\b/, 'Kia'], [/tata/, 'Tata'], [/\bmg\b/, 'MG'],
    [/shell/, 'Shell'], [/statiq/, 'Statiq']
  ];
  function cpoOf(x) {
    if (!isBlank(x.parent)) return x.parent;
    const s = (x.station + ' ' + x.charger).toLowerCase();
    for (const [re, n] of CPO_RULES) if (re.test(s)) return n;
    if (!isBlank(x.account)) return x.account;
    return 'Other';
  }

  /* =====================================================================
     2. READ CRISTALINA GRID (AG Grid via React)
     ===================================================================== */
  function fiberOf(el) {
    const k = el && Object.keys(el).find(k => k.startsWith('__reactFiber'));
    return k ? el[k] : null;
  }

  function gridRows() {
    let f = fiberOf(document.querySelector('.ag-root-wrapper'));
    for (let i = 0; i < 80 && f; i++, f = f.return) {
      const p = f.memoizedProps;
      if (p && Array.isArray(p.rowData)) return p.rowData;
    }
    return null;
  }

  function gridApi() {
    let f = fiberOf(document.querySelector('.ag-root-wrapper'));
    for (let i = 0; i < 20 && f; i++, f = f.return) {
      const sn = f.stateNode;
      if (sn && sn.api && sn.api.getGridOption) return sn.api;
    }
    return null;
  }

  function norm(r) {
    const planS = rt(r.planned_date), idS = rt(r.complaint_id);
    return {
      id: (idS.match(/\d+/) || [''])[0],
      onHold: /on hold/i.test(idS),
      status: statusOf(r.status),
      plan: isBlank(planS) ? '' : planS,
      eng: rt(r.assigned_engineer),
      asp: rt(r.assigned_asp_engineer),
      aspCo: rt(r.asp_engineering_company_name),
      vendor: rt(r.assigned_vendor),
      station: rt(r.station_name),
      charger: rt(r.charger_name),
      chargerType: rt(r.charger_type || r.chargerType || r.charger_category || r.charger_model_type || r.evse_type),
      type: rt(r.complaint_type),
      sub: rt(r.subtype),
      prio: rt(r.priority),
      dept: rt(r.department),
      zone: rt(r.zone),
      state: rt(r.state),
      city: rt(r.city),
      parent: rt(r.parent_account_name),
      account: rt(r.account_name),
      created: rt(r.created_at),
      holdTat: rt(r.on_hold_tat),
      cin: rt(r.cin),
      problem: rt(r.problem_reported),
      address: rt(r.address),
      custName: rt(r.customer_name),
      custNo: rt(r.customer_number),
      oem: rt(r.parent_account_name),
      spare: rt(r.part_replaced),
      comment: rt(r.latest_comment || r.last_comment || r.comment)
    };
  }

  let newIds = new Set();
  function enrich(x, dayStart, nowMs) {
    const t = dayStart || today0(), now = nowMs || Date.now();
    const pd = parseDate(x.plan), cd = parseDate(x.created);
    x.engBlank = isBlank(x.eng);
    x.aspBlank = isBlank(x.asp);
    x.isOpen = OPEN_ST.includes(x.status);
    x.late = pd ? Math.round((t - new Date(pd).setHours(0, 0, 0, 0)) / 86400000) : null;
    x.tatHrs = cd ? Math.max(0, Math.floor((now - cd.getTime()) / 3600000)) : '';
    x.ageDays = cd ? Math.max(0, Math.floor((now - cd.getTime()) / 86400000)) : 0;
    x.planStatus = !pd ? 'No Plan' : x.late > 0 ? 'Passed' : x.late === 0 ? 'Due Today' : 'Upcoming';
    x.over = x.planStatus === 'Passed' && x.isOpen;
    x.planFmt = fmtD(pd);
    x.pday = !pd ? 'No Plan' : x.late > 0 ? 'Overdue' : x.late === 0 ? 'Today' : x.late === -1 ? 'Tomorrow' : x.late >= -6 ? fmtD(pd).slice(0, 6) : 'Later';
    x.cpo = cpoOf(x);
    x.aging = x.ageDays <= 2 ? '0-2 days' : x.ageDays <= 7 ? '3-7 days' : x.ageDays <= 15 ? '8-15 days' : x.ageDays <= 30 ? '16-30 days' : '30+ days';
    x.isNew = newIds.has(x.id);

    let score = 0;
    const why = [];
    if (x.over) { score += 1000 + x.late * 10; why.push(`Plan passed ${x.late}d`); }
    else if (x.planStatus === 'Due Today') { score += 600; why.push('Due today'); }
    if (x.engBlank) { score += 300; why.push('No Statiq ER'); }
    if (x.planStatus === 'No Plan') { score += 200; why.push('No plan date'); }
    if (/critical/i.test(x.prio)) { score += 150; why.push('Critical'); }
    else if (/high/i.test(x.prio)) score += 50;
    if (x.onHold) why.push('On hold');
    score += x.ageDays * 3;

    x.score = score;
    x.why = why.join(' · ') || (x.ageDays > 7 ? `Aged ${x.ageDays}d` : '');
    x.below = x.over ? `Yes (${x.late}d late)` : x.planStatus === 'No Plan' ? 'No plan' : 'No';
    x.holdTxt = x.onHold ? 'Yes' + (cell(x.holdTat) ? ' · ' + x.holdTat : '') : (cell(x.holdTat) ? 'Was on hold · ' + x.holdTat : 'No');

    if (isBlank(x.chargerType)) {
      const ct = (x.charger + ' ' + x.station).toLowerCase();
      x.chargerType = /\bac\b|type.?2|7\.4|11\s?kw|22\s?kw/.test(ct) ? 'AC' :
        /\bdc\b|ccs2|gb.?t|30\s?kw|50\s?kw|60\s?kw|120\s?kw|240\s?kw/.test(ct) ? 'DC' : 'Not Available';
    }
    x.blob = [x.id, x.cin, x.charger, x.chargerType, x.problem, x.eng, x.asp, x.aspCo, x.station, x.city, x.state, x.cpo, x.sub, x.type].join(' ').toLowerCase();
    return x;
  }

  const VIEW = [
    ['Complaint-ID', r => r.id], ['Charger Name', r => r.charger], ['CIN', r => r.cin], ['State', r => r.state], ['City', r => r.city],
    ['Reported Problem', r => r.problem], ['Address', r => r.address], ['Customer Name', r => r.custName], ['Mobile Number', r => r.custNo],
    ['OEM', r => r.oem], ['CPO', r => r.cpo], ['Required Spare', r => r.spare], ['Ageing', r => r.ageDays], ['TAT in Hrs', r => r.tatHrs],
    ['Column1', () => ''], ['Rating', () => ''], ['Dependency', () => ''], ['Remarks', r => r.why],
    ['ASP ER Name2', r => cell(r.aspCo) || cell(r.vendor)], ['Planned Date', r => r.planFmt], ['ASP engineer Name', r => cell(r.asp)],
    ['Statiq Engineer', r => cell(r.eng)], ['On Hold', r => r.holdTxt], ['Latest Comment', r => cell(r.comment)], ['ER Planned Below Schedule', r => r.below]
  ];
  const tsv = rows => [VIEW.map(c => c[0]).join('\t')]
    .concat(rows.map(r => VIEW.map(c => cell(c[1](r)).replace(/[\t\n\r]+/g, ' ')).join('\t')))
    .join('\n');

  /* =====================================================================
     3. STATE + MEMOIZED CACHE FOR FAST RENDERING
     ===================================================================== */
  let store = new Map(), scannedAt = null, mode = 'page';
  let pref = { zone: [], state: [], dept: [], st: OPEN_ST.slice(), auto: 0, topN: 10, layout: true };
  try { Object.assign(pref, JSON.parse(localStorage.getItem(PREF) || '{}')); } catch (e) {}
  pref.auto = 0; // Manual refresh only — never auto-refresh
  ['zone', 'state', 'dept'].forEach(k => { if (!Array.isArray(pref[k])) pref[k] = pref[k] ? [pref[k]] : []; });
  if (!Array.isArray(pref.st)) pref.st = OPEN_ST.slice();
  const savePref = () => { try { localStorage.setItem(PREF, JSON.stringify(pref)); } catch (e) {} };

  let dataEpoch = 1;
  try {
    const c = JSON.parse(localStorage.getItem(CACHE) || 'null');
    if (c && c.rows) {
      c.rows.forEach(r => store.set(r.id, r));
      scannedAt = c.at;
      newIds = new Set(c.newIds || []);
      mode = 'scan';
    }
  } catch (e) {}

  let view = sessionStorage.getItem(VIEWKEY) || 'complaints';
  let mobileTab = 'queue'; // 'queue' | 'analytics' | 'matrix'
  let mobileCardMode = true; // default Cards on mobile, toggleable to Table
  let mobileFiltersOpen = false;
  let mobileMoreOpen = false;
  let liveBarExpanded = false; // collapsed by default on mobile so no popups or clutter!
  let filters = {}, kpi = 'all', q = '', sortKey = 'score', sortDir = -1;
  let scanning = false, stopScan = false, showList = false, lastView = [], openMultiKey = '';
  let lastReportedSnapshotKey = '';

  let cachedRawKey = '', cachedRawList = [];
  let cachedBaseKey = '', cachedBaseList = [];
  const invalidateDataCache = () => { dataEpoch++; cachedRawKey = ''; cachedBaseKey = ''; };

  /* =====================================================================
     4. STYLES (Fast Mobile-First Cards + Desktop Layout + Silent Scan)
     ===================================================================== */
  if (!document.getElementById('nq-style')) {
    const css = document.createElement('style');
    css.id = 'nq-style';
    css.textContent = `
  .nq, .nq *{box-sizing:border-box;font-family:MarkPro,'Plus Jakarta Sans','Segoe UI',Arial,sans-serif;-webkit-tap-highlight-color:transparent}
  .nq{color:${C.navy};max-width:100%;overflow-x:hidden}
  .nq-hide{display:none !important}
  /* Silence Cristalina dropdown/filter popups while silent scan runs */
  body.nq-silent-ui .MuiPopover-root,
  body.nq-silent-ui .MuiModal-root,
  body.nq-silent-ui [class*="selectList"]{
    opacity:0 !important;pointer-events:none !important;transition:none !important
  }
  /* Prevent accidental AG Grid column-header filter popups on mobile touch */
  body.nq-mobile-mode .ag-header-cell-menu-button,
  body.nq-mobile-mode .ag-header-icon.ag-filter-icon{display:none !important}
  body.nq-mobile-mode .ag-header-cell{padding-left:6px !important;padding-right:6px !important}
  /* Universal Copy & Paste text selection across Cristalina */
  .ag-cell, .ag-cell-value, .MuiDrawer-paper *, .nq-mcard *, .nq td, .nq th, input, textarea{
    -webkit-user-select:text !important;user-select:text !important;-webkit-touch-callout:default !important
  }

  /* Tab bar */
  .nq-tabs{display:flex;gap:18px;border-bottom:1px solid ${C.line};margin:0 0 10px;padding:0 2px;overflow-x:auto;-webkit-overflow-scrolling:touch;scrollbar-width:none}
  .nq-tabs::-webkit-scrollbar{display:none}
  .nq-tab{font-size:13px;font-weight:600;color:${C.light};padding:10px 0;cursor:pointer;border-bottom:2px solid transparent;margin-bottom:-1px;display:flex;align-items:center;gap:6px;white-space:nowrap}
  .nq-tab:hover{color:${C.navy}}
  .nq-tab.on{color:${C.navy};border-bottom-color:${C.navy}}
  .nq-badge{background:${C.orange};color:#fff;border-radius:9px;font-size:10px;padding:0 6px;line-height:16px}

  /* Insight strip */
  .nq-strip{display:flex;gap:8px;flex-wrap:wrap;margin:0 0 10px}
  .nq-pill{display:flex;align-items:center;gap:6px;background:#fff;border:1px solid ${C.line};border-radius:10px;padding:7px 11px;cursor:pointer;box-shadow:0 1px 4px rgba(16,25,65,.04);font-size:12px;color:${C.muted};min-height:36px;white-space:nowrap}
  .nq-pill b{font-size:14px;color:${C.navy}}
  .nq-pill:active,.nq-pill:hover{border-color:${C.orange}}
  .nq-dot{width:8px;height:8px;border-radius:50%;display:inline-block;flex:none}
  .nq-strip .nq-meta{margin-left:auto;font-size:11px;color:${C.light};align-self:center}

  /* Live Complaints quick filters */
  .nq-livebar{display:flex;flex-direction:column;gap:8px;margin:0 0 10px;padding:10px 12px;background:#fff;border:1px solid #E7EAF1;border-radius:12px;box-shadow:0 3px 12px rgba(16,25,65,.04)}
  .nq-livebar-head{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
  .nq-livebar-title{font-size:11.5px;font-weight:700;color:${C.navy};letter-spacing:.2px}
  .nq-livebar-hint{font-size:11px;color:${C.muted}}
  .nq-livebar-actions{margin-left:auto;display:flex;gap:6px;flex-wrap:wrap;align-items:center}
  .nq-livebar-actions button,.nq-livechip{border:1px solid #E1E5ED;background:#fff;color:${C.navy};border-radius:8px;min-height:32px;padding:5px 10px;font-size:11.5px;font-weight:600;cursor:pointer;white-space:nowrap}
  .nq-livebar-actions button:hover,.nq-livechip:hover{border-color:${C.orange};background:#FFF5F1;color:${C.orange}}
  .nq-livechips{display:flex;gap:6px;flex-wrap:wrap;-webkit-overflow-scrolling:touch}
  .nq-livechip{display:inline-flex;align-items:center;gap:5px}
  .nq-livechip:before{content:'⌄';font-size:12px;color:${C.orange}}
  .nq-live-target{outline:3px solid rgba(252,87,53,.35)!important;outline-offset:3px!important;border-radius:8px!important}

  /* NOC view controls */
  .nq-head{display:flex;align-items:center;gap:8px;flex-wrap:wrap;margin-bottom:10px}
  .nq-title{font-size:16px;font-weight:700}
  .nq-sub{font-size:11.5px;color:${C.muted}}
  .nq-grow{flex:1}
  .nq select,.nq input{height:36px;border:1px solid #DADDE5;border-radius:9px;background:#fff;color:${C.navy};font-size:12.5px;padding:0 10px;outline:none}
  .nq select:focus,.nq input:focus{border-color:${C.orange}}
  .nq-btn{height:36px;border-radius:9px;font-size:12px;font-weight:600;padding:0 12px;cursor:pointer;border:1px solid ${C.orange};background:#fff;color:${C.orange};display:inline-flex;align-items:center;justify-content:center;gap:6px;white-space:nowrap}
  .nq-btn:active{transform:scale(.98)}
  .nq-btn.pri{background:${C.orange};color:#fff}
  .nq-btn.on{background:${C.navy};border-color:${C.navy};color:#fff}
  .nq-btn.sec{border-color:#DADDE5;color:${C.navy};background:#fff}
  .nq-chipsel{display:inline-flex;border:1px solid #DADDE5;border-radius:9px;overflow-x:auto;max-width:100%;-webkit-overflow-scrolling:touch;scrollbar-width:none}
  .nq-chipsel::-webkit-scrollbar{display:none}
  .nq-chipsel span{font-size:11.5px;padding:0 10px;line-height:34px;cursor:pointer;color:${C.muted};border-right:1px solid #DADDE5;background:#fff;white-space:nowrap}
  .nq-chipsel span:last-child{border-right:0}
  .nq-chipsel span.on{background:${C.navy};color:#fff;font-weight:600}
  .nq-progress{height:4px;background:${C.line};border-radius:3px;overflow:hidden;margin:-2px 0 8px}
  .nq-progress i{display:block;height:100%;width:0;background:${C.orange};transition:width .2s}
  .nq-msg{font-size:11.5px;color:${C.muted};margin:-2px 0 8px;min-height:14px}

  /* Sub-tabs on Mobile NOC */
  .nq-subtabs{display:none;gap:6px;margin-bottom:10px;background:#EDF0F7;padding:4px;border-radius:11px}
  .nq-subtab{flex:1;text-align:center;font-size:12px;font-weight:600;color:${C.muted};padding:8px 6px;border-radius:8px;cursor:pointer;white-space:nowrap}
  .nq-subtab.on{background:#fff;color:${C.navy};box-shadow:0 2px 6px rgba(16,25,65,.08)}

  /* KPIs */
  .nq-kpis{display:grid;grid-template-columns:repeat(auto-fill,minmax(145px,1fr));gap:8px;margin-bottom:10px}
  .nq-card{background:#fff;border-radius:12px;padding:10px 12px;box-shadow:0 2px 10px rgba(16,25,65,.04);cursor:pointer;border:1px solid #EDF0F5;position:relative}
  .nq-card.on{border-color:${C.orange};background:#FFF8F5}
  .nq-card .l{font-size:11.5px;font-weight:500;color:${C.muted};display:flex;align-items:center;gap:6px}
  .nq-card .v{font-size:21px;font-weight:700;margin-top:3px;color:${C.navy}}

  /* Filter chips & Multi-selects */
  .nq-filters{display:flex;gap:6px;flex-wrap:wrap;margin:0 0 10px}
  .nq-fchip{background:#FFF3EF;color:${C.orange};border:1px solid #FFD2C6;border-radius:14px;font-size:11.5px;padding:5px 10px;cursor:pointer;display:inline-flex;align-items:center;gap:5px}
  .nq-fchip.clear{background:#fff;color:${C.muted};border-color:#DADDE5}
  .nq-qf{display:grid;grid-template-columns:repeat(auto-fill,minmax(170px,1fr));gap:8px;background:#fff;border:1px solid #EDF0F5;border-radius:12px;padding:10px 12px;margin-bottom:10px;box-shadow:0 3px 12px rgba(16,25,65,.04)}
  .nq-qfi{display:flex;flex-direction:column;gap:3px;font-size:11px;color:${C.muted};font-weight:500}
  .nq-qfi.on span{color:${C.orange}}
  .nq-ms{position:relative;min-width:135px;font-size:12px}
  .nq-ms summary{list-style:none;cursor:pointer;min-height:36px;border:1px solid #D9DFEA;border-radius:9px;padding:9px 28px 9px 10px;background:#fff;color:${C.navy};font-weight:600;position:relative;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
  .nq-ms summary::-webkit-details-marker{display:none}
  .nq-ms summary:after{content:'⌄';position:absolute;right:10px;top:7px;font-size:15px;color:${C.muted}}
  .nq-ms[open] summary{border-color:${C.orange};background:#FFF8F5}
  .nq-ms .nq-ms-menu{position:absolute;top:40px;left:0;min-width:220px;width:max-content;max-width:300px;max-height:280px;overflow:auto;z-index:1000;background:#fff;border:1px solid #E5E8EF;border-radius:12px;padding:9px;box-shadow:0 12px 30px rgba(16,25,65,.16)}
  .nq-ms .nq-ms-tools{display:flex;gap:6px;margin-bottom:7px;position:sticky;top:0;background:#fff;padding-bottom:6px}
  .nq-ms .nq-ms-tools button{border:0;background:#F3F5F9;border-radius:6px;padding:6px 10px;color:${C.navy};font-size:11.5px;font-weight:600;cursor:pointer}
  .nq-ms .nq-ms-search{width:100%;height:34px;margin-bottom:7px}
  .nq-ms .nq-ms-opt{display:flex;align-items:center;gap:8px;padding:8px 6px;border-radius:6px;color:${C.navy};font-weight:400;cursor:pointer;min-height:36px}
  .nq-ms .nq-ms-opt:hover{background:#FFF5F1}
  .nq-ms .nq-ms-opt input{width:16px;height:16px;accent-color:${C.orange}}
  .nq-qf .nq-ms{min-width:0;width:100%}
  .nq-qf .nq-ms summary{font-weight:500}
  .nq-qf .nq-ms .nq-ms-menu{width:100%;min-width:210px}

  /* Panels & Tables */
  .nq-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(270px,1fr));gap:10px}
  .nq-panel{background:#fff;border:1px solid #EDF0F5;border-radius:12px;box-shadow:0 2px 10px rgba(16,25,65,.04);padding:10px 12px}
  .nq-panel h4{margin:0 0 8px;font-size:13px;font-weight:700;color:${C.navy};display:flex;align-items:center;gap:8px;flex-wrap:wrap}
  .nq-panel .sc{max-height:260px;overflow:auto;-webkit-overflow-scrolling:touch}
  .nq-wide{grid-column:1/-1}
  .nq table{width:100%;border-collapse:collapse;font-size:12px}
  .nq th{position:sticky;top:0;background:#FAFBFC;color:${C.muted};font-weight:600;text-align:left;padding:7px 8px;border-bottom:1px solid ${C.line};white-space:nowrap;z-index:1}
  .nq th[data-sort]{cursor:pointer}
  .nq td{padding:7px 8px;border-bottom:1px solid ${C.line};white-space:nowrap;max-width:200px;overflow:hidden;text-overflow:ellipsis;color:${C.navy}}
  .nq td.n{text-align:right;font-variant-numeric:tabular-nums}
  .nq tr.f{cursor:pointer}.nq tr.f:hover td{background:#FFF8F5}
  .nq tr.sel td{background:#FFEDE7}
  .nq .nq-action-table{min-width:1850px}
  .nq .nq-action-table th:nth-child(-n+6),.nq .nq-action-table td:nth-child(-n+6){position:sticky;background:#fff;z-index:3}
  .nq .nq-action-table th:nth-child(-n+6){background:#FAFBFC;z-index:5}
  .nq .nq-action-table th:nth-child(1),.nq .nq-action-table td:nth-child(1){left:0;min-width:110px;width:110px}
  .nq .nq-action-table th:nth-child(2),.nq .nq-action-table td:nth-child(2){left:110px;min-width:170px;width:170px}
  .nq .nq-action-table th:nth-child(3),.nq .nq-action-table td:nth-child(3){left:280px;min-width:125px;width:125px}
  .nq .nq-action-table th:nth-child(4),.nq .nq-action-table td:nth-child(4){left:405px;min-width:100px;width:100px}
  .nq .nq-action-table th:nth-child(5),.nq .nq-action-table td:nth-child(5){left:505px;min-width:105px;width:105px}
  .nq .nq-action-table th:nth-child(6),.nq .nq-action-table td:nth-child(6){left:610px;min-width:190px;width:190px;box-shadow:5px 0 7px -6px rgba(16,25,65,.45)}
  .nq .nq-action-table tr:hover td:nth-child(-n+6){background:#FFF8F5}

  /* Mobile Complaint Cards (native-feeling, zero horizontal scroll) */
  .nq-mcards{display:flex;flex-direction:column;gap:9px}
  .nq-mcard{background:#fff;border:1px solid #E8ECF3;border-radius:13px;padding:11px 12px;box-shadow:0 2px 8px rgba(16,25,65,.04);display:flex;flex-direction:column;gap:6px;border-left:4px solid ${C.blue}}
  .nq-mcard.ovr{border-left-color:${C.red};background:#FFFBFB}
  .nq-mcard.tod{border-left-color:${C.amber};background:#FFFDF6}
  .nq-mcard-top{display:flex;align-items:center;gap:6px;flex-wrap:wrap}
  .nq-mcard-id{font-size:14px;font-weight:800;color:#1F4FD8;text-decoration:underline;cursor:pointer;padding:2px 0}
  .nq-mcard-pill{font-size:10.5px;font-weight:700;padding:2px 7px;border-radius:6px;background:#F1F5F9;color:${C.navy}}
  .nq-mcard-pill.red{background:#FEE2E2;color:#B91C1C}
  .nq-mcard-pill.amb{background:#FEF3C7;color:#B45309}
  .nq-mcard-pill.grn{background:#DCFCE7;color:#15803D}
  .nq-mcard-pill.pur{background:#F3E8FF;color:#6D28D9}
  .nq-mcard-title{font-size:13px;font-weight:700;color:${C.navy};line-height:1.3}
  .nq-mcard-sub{font-size:11.5px;color:${C.muted};line-height:1.35}
  .nq-mcard-prob{font-size:12px;color:#334155;line-height:1.35;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}
  .nq-mcard-meta{display:flex;flex-wrap:wrap;gap:6px;font-size:11px;color:${C.muted}}
  .nq-mcard-meta span{background:#F8FAFC;border:1px solid #E2E8F0;border-radius:6px;padding:2px 7px}
  .nq-mcard-act{display:flex;gap:6px;margin-top:2px;flex-wrap:wrap}
  .nq-mcard-act button,.nq-mcard-act a{flex:1;min-width:68px;height:34px;border-radius:8px;border:1px solid #E2E8F0;background:#fff;color:${C.navy};font-size:11.5px;font-weight:600;display:inline-flex;align-items:center;justify-content:center;gap:4px;text-decoration:none;cursor:pointer}
  .nq-mcard-act .open-btn{background:${C.navy};border-color:${C.navy};color:#fff}
  .nq-mcard-act .wa-btn{border-color:#BBF7D0;background:#F0FDF4;color:#15803D}

  .nq .cp{margin-left:6px;color:${C.light};cursor:pointer;font-size:12px;padding:2px 4px}
  .nq .cp:hover{color:${C.orange}}
  .nq-mx td.mx{cursor:pointer;font-weight:600}
  .nq-mx td.mx:hover{background:#FFEDE7}
  .nq-mx td.today{color:${C.amber}}
  .nq-mx td.z{color:#D5D8E0}
  .nq-mx td.sel{background:#FFEDE7;outline:1px solid ${C.orange}}
  .nq-mx tr.tot td{background:#FAFBFC;border-bottom:2px solid ${C.line}}
  .nq-mx th:first-child,.nq-mx td:first-child{position:sticky;left:0;background:#fff;z-index:2}
  .nq-mx th:first-child{z-index:3;background:#FAFBFC}
  .MuiDrawer-paper.nq-cd{width:min(1120px,95vw) !important;transition:width .15s}
  .nq-cd .nq-split{display:grid !important;grid-template-columns:minmax(0,1fr) 400px;grid-template-rows:auto auto 1fr;height:100%;min-height:0}
  .nq-cd .nq-split>div:nth-child(1){grid-column:1/-1}
  .nq-cd .nq-split>div:nth-child(2){display:none !important}
  .nq-cd .nq-split>div:nth-child(3){display:block !important;width:auto !important;height:auto !important;grid-column:1;grid-row:3;overflow:auto;border-right:1px solid ${C.line};min-height:0}
  .nq-cd .nq-split>div:nth-child(4){display:flex !important;grid-column:2;grid-row:3;min-height:0;height:auto !important;width:auto !important;background:#FCFCFD}
  .nq .bar{position:relative}
  .nq-panel td.bar{max-width:140px}
  body.nq-noc-on li[class*="active"]:not(#nq-nav){background:transparent !important}
  body.nq-noc-on li[class*="active"]:not(#nq-nav) span{color:rgb(160,168,192) !important;font-weight:400 !important}
  .nq .bar i{position:absolute;left:0;top:5px;bottom:5px;background:#FFE4DB;border-radius:3px;z-index:0}
  .nq .bar span{position:relative;z-index:1}
  .nq .late{color:${C.red};font-weight:600}
  .nq .bl{color:${C.light};font-style:italic}
  .nq .lnk{color:#1F4FD8;text-decoration:underline;cursor:pointer}
  .nq .new{background:${C.green};color:#fff;border-radius:4px;font-size:9.5px;padding:1px 5px;margin-left:4px;font-weight:700}
  .nq .why{color:${C.red};font-size:11.5px}
  .nq tr.ovr td{background:#FFF5F5}
  #nq-toast{position:fixed;bottom:22px;left:50%;transform:translateX(-50%);background:${C.navy};color:#fff;padding:9px 16px;border-radius:10px;z-index:99999;font:12.5px MarkPro,'Plus Jakarta Sans','Segoe UI',Arial;display:none;box-shadow:0 6px 16px rgba(16,25,65,.25);max-width:90vw;text-align:center}
  .nq-nav-active{background:rgba(255,255,255,.1) !important;border-radius:8px}
  .nq-nav-active a, .nq-nav-active span{color:#fff !important;font-weight:600 !important}
  .ag-header-cell[col-id^="nq_"] .ag-header-cell-text{font-size:12px;font-weight:700;color:rgb(112,117,141);font-family:MarkPro,'Plus Jakarta Sans','Segoe UI',Arial,sans-serif}
  .ag-row.nq-over .ag-cell{background:#FFF1F1 !important}
  .ag-row.nq-today .ag-cell{background:#FFFBEA !important}
  .ag-row.nq-noeng .ag-cell:first-child{box-shadow:inset 4px 0 0 ${C.amber}}

  /* MOBILE-FIRST CUSTOMIZATION (active in Mobile View; disabled automatically in Desktop View) */
  body.nq-mobile-mode .nq-subtabs{display:flex}
  body.nq-mobile-mode .nq-strip{flex-wrap:nowrap;overflow-x:auto;padding-bottom:3px;scrollbar-width:none}
  body.nq-mobile-mode .nq-strip::-webkit-scrollbar{display:none}
  body.nq-mobile-mode .nq-strip .nq-meta{display:none}
  body.nq-mobile-mode .nq-livebar{padding:8px 10px;gap:6px}
  body.nq-mobile-mode .nq-livebar-hint{display:none}
  body.nq-mobile-mode .nq-livechips{flex-wrap:nowrap;overflow-x:auto;padding:2px 1px 4px;scrollbar-width:none}
  body.nq-mobile-mode .nq-livechips::-webkit-scrollbar{display:none}
  body.nq-mobile-mode .nq-head{gap:6px;margin-bottom:8px}
  body.nq-mobile-mode .nq-head #nq-q{width:100% !important;height:40px;font-size:13.5px}
  body.nq-mobile-mode .nq-kpis{grid-template-columns:repeat(2,minmax(0,1fr));gap:7px}
  body.nq-mobile-mode .nq-card{padding:9px 10px}
  body.nq-mobile-mode .nq-card .v{font-size:19px}
  body.nq-mobile-mode .nq-qf{grid-template-columns:1fr;gap:7px;padding:9px}
  body.nq-mobile-mode .nq-grid{grid-template-columns:1fr}
  /* Inline expandable multi-select menu on mobile (NEVER a floating popup!) */
  body.nq-mobile-mode .nq-ms{width:100%;min-width:0}
  body.nq-mobile-mode .nq-ms .nq-ms-menu{
    position:static !important;width:100% !important;min-width:0 !important;max-width:none !important;
    max-height:220px;margin-top:6px;box-shadow:none;border-color:#E2E8F0;background:#FAFBFD
  }
  /* Freeze only Column 1 in table mode on mobile */
  body.nq-mobile-mode .nq .nq-action-table th:nth-child(n+2):nth-child(-n+6),
  body.nq-mobile-mode .nq .nq-action-table td:nth-child(n+2):nth-child(-n+6){
    position:static !important;left:auto !important;box-shadow:none !important;z-index:auto !important
  }
  body.nq-mobile-mode .nq .nq-action-table th:nth-child(1),
  body.nq-mobile-mode .nq .nq-action-table td:nth-child(1){
    box-shadow:4px 0 7px -5px rgba(16,25,65,.35)
  }
  /* Mobile-friendly Complaint Detail Drawer */
  body.nq-mobile-mode .MuiDrawer-paper.nq-cd{width:100vw !important;max-width:100vw !important}
  body.nq-mobile-mode .nq-cd .nq-split{
    display:flex !important;flex-direction:column !important;height:100% !important;overflow:auto !important
  }
  body.nq-mobile-mode .nq-cd .nq-split>div:nth-child(3){
    border-right:0 !important;border-bottom:1px solid ${C.line};overflow:visible !important;flex:none !important
  }
  body.nq-mobile-mode .nq-cd .nq-split>div:nth-child(4){
    width:100% !important;flex:none !important;min-height:260px
  }

  /* Field Service Report (FSR) Site-Visit Column & Modal */
  .nq-sv-fsr-bar{grid-column:1 / -1;width:100%;box-sizing:border-box;margin:12px 0 8px;padding:11px 13px;border-radius:11px;border:1.5px solid #BFDBFE;background:linear-gradient(135deg,#EFF6FF 0%,#F8FAFC 100%);display:flex;flex-wrap:wrap;align-items:center;gap:8px;box-shadow:0 2px 8px rgba(0,74,173,.08)}
  .nq-sv-fsr-bar .nq-sv-info{flex:1;min-width:190px}
  .nq-sv-fsr-bar .nq-sv-title{font-size:12.5px;font-weight:800;color:#004AAD;display:flex;align-items:center;gap:6px}
  .nq-sv-fsr-bar .nq-sv-sub{font-size:11px;color:#475569;margin-top:2px;line-height:1.35}
  .nq-sv-fsr-bar .nq-sv-btns{display:flex;gap:6px;flex-wrap:wrap}
  .nq-sv-fsr-bar button{height:34px;border-radius:8px;padding:0 11px;font-size:11.5px;font-weight:700;cursor:pointer;border:1px solid #004AAD;background:#004AAD;color:#fff;white-space:nowrap}
  .nq-sv-fsr-bar button.sec{background:#fff;color:#004AAD}
  .nq-sv-fsr-bar button.grn{background:#16A34A;border-color:#16A34A;color:#fff}

  #nq-fsr-modal{position:fixed;inset:0;z-index:2147483647;background:rgba(15,23,42,.72);display:flex;align-items:center;justify-content:center;padding:6px;pointer-events:auto !important}
  #nq-fsr-modal *{box-sizing:border-box;font-family:'Plus Jakarta Sans','Segoe UI',Arial,sans-serif;-webkit-user-select:text !important;user-select:text !important}
  .nq-fsr-shell{width:min(920px,100%);height:94vh;max-height:94vh;background:#fff;border-radius:14px;overflow:hidden;display:flex;flex-direction:column;box-shadow:0 20px 50px rgba(0,0,0,.35)}
  .nq-fsr-topbar{background:#101941;color:#fff;padding:10px 14px;display:flex;align-items:center;gap:8px;flex:none}
  .nq-fsr-topbar h3{margin:0;font-size:14.5px;font-weight:700;flex:1}
  .nq-fsr-topbar button{background:rgba(255,255,255,.14);border:0;color:#fff;border-radius:8px;min-width:34px;height:36px;padding:0 10px;font-weight:700;cursor:pointer}
  .nq-fsr-body{flex:1;overflow-y:auto;-webkit-overflow-scrolling:touch;padding:12px 14px;background:#F8FAFC}
  .nq-fsr-card{background:#fff;border:1px solid #E2E8F0;border-radius:12px;overflow:hidden;box-shadow:0 2px 10px rgba(0,0,0,.04)}
  .nq-fsr-hdr{display:flex;align-items:center;gap:14px;padding:14px 16px;background:#fff;flex-wrap:wrap}
  .nq-fsr-hdr-info{flex:1;min-width:200px;border-left:2px solid #E2E8F0;padding-left:14px}
  .nq-fsr-hdr-info h2{margin:0;font-size:16px;color:#004AAD;text-transform:uppercase;font-weight:800}
  .nq-fsr-hdr-info p{margin:4px 0 0;font-size:11.5px;color:#64748B;line-height:1.4}
  .nq-fsr-titlebar{background:#004AAD;color:#fff;text-align:center;padding:9px;font-size:13px;font-weight:700;letter-spacing:2px;text-transform:uppercase}
  .nq-fsr-sec{padding:12px 14px;border-top:1px solid #F1F5F9}
  .nq-fsr-sech{margin:0 0 10px;font-size:12.5px;font-weight:800;color:#004AAD;text-transform:uppercase;border-bottom:2px solid #EFF6FF;padding-bottom:4px}
  .nq-fsr-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(175px,1fr));gap:10px}
  .nq-fsr-grid.compact{grid-template-columns:repeat(auto-fill,minmax(130px,1fr));gap:8px}
  .nq-fsr-fg{display:flex;flex-direction:column;gap:4px}
  .nq-fsr-fg label{font-size:11px;font-weight:700;color:#475569}
  .nq-fsr-fg input,.nq-fsr-fg select,.nq-fsr-fg textarea{width:100%;min-height:40px;padding:8px 10px;font-size:14px;border:1.5px solid #CBD5E1;border-radius:8px;background:#fff;color:#0F172A;outline:none;pointer-events:auto !important;touch-action:manipulation;-webkit-appearance:auto}
  .nq-fsr-fg input:focus,.nq-fsr-fg select:focus,.nq-fsr-fg textarea:focus{border-color:#004AAD;box-shadow:0 0 0 2px rgba(0,74,173,.14)}
  .nq-fsr-fg textarea{min-height:76px;resize:vertical}
  .nq-fsr-tblwrap{overflow-x:auto;-webkit-overflow-scrolling:touch;margin-bottom:6px}
  .nq-fsr-tbl{width:100%;border-collapse:collapse;font-size:12.5px;min-width:480px}
  .nq-fsr-tbl th,.nq-fsr-tbl td{border:1px solid #CBD5E1;padding:5px}
  .nq-fsr-tbl th{background:#F1F5F9;color:#004AAD;font-weight:700;text-align:left}
  .nq-fsr-tbl input{width:100%;min-height:36px;padding:6px 8px;font-size:13px;border:1px solid #CBD5E1;border-radius:6px;background:#fff;color:#0F172A;pointer-events:auto !important}
  .nq-fsr-addbtn{background:#EFF6FF;color:#004AAD;border:1px solid #BFDBFE;border-radius:7px;padding:6px 11px;font-size:11.5px;font-weight:700;cursor:pointer}
  .nq-fsr-delbtn{background:#FEE2E2;color:#B91C1C;border:0;border-radius:5px;padding:4px 8px;font-size:11px;font-weight:700;cursor:pointer}
  .nq-fsr-gal{display:flex;flex-wrap:wrap;gap:8px;margin-top:8px;min-height:28px;align-items:flex-start}
  .nq-fsr-gitem{position:relative;max-width:168px;border-radius:8px;border:1px solid #CBD5E1;overflow:hidden;background:#F8FAFC}
  .nq-fsr-gitem img{width:auto;height:auto;max-width:166px;max-height:166px;object-fit:contain;display:block}
  .nq-fsr-gitem button{position:absolute;top:3px;right:3px;width:22px;height:22px;border-radius:50%;border:0;background:rgba(220,38,38,.92);color:#fff;font-size:13px;line-height:1;cursor:pointer}
  .nq-fsr-camrow{display:flex;flex-wrap:wrap;gap:6px;align-items:center}
  .nq-fsr-cambtn{display:inline-flex;align-items:center;gap:5px;min-height:36px;padding:6px 11px;border-radius:8px;border:1px solid #004AAD;background:#EFF6FF;color:#004AAD;font-size:12px;font-weight:700;cursor:pointer}
  .nq-fsr-cambtn.gps{background:#004AAD;color:#fff}
  .nq-fsr-sigbox{flex:1;min-width:220px;display:flex;flex-direction:column;gap:6px}
  .nq-fsr-sigbox canvas{width:100%;height:110px;border:1.5px dashed #94A3B8;border-radius:8px;background:#fff;touch-action:none}
  .nq-fsr-sigbtns{display:flex;gap:6px}
  .nq-fsr-sigbtns button{flex:1;height:32px;border-radius:7px;border:1px solid #004AAD;background:#fff;color:#004AAD;font-size:11.5px;font-weight:700;cursor:pointer}
  .nq-fsr-sigbtns button.sign{background:#004AAD;color:#fff}
  .nq-fsr-foot{background:#fff;border-top:1px solid #E2E8F0;padding:10px 14px;display:flex;flex-wrap:wrap;gap:8px;align-items:center;flex:none}
  .nq-fsr-foot .chk{display:inline-flex;align-items:center;gap:6px;font-size:12px;font-weight:700;color:#1E293B;margin-right:auto;cursor:pointer}
  .nq-fsr-foot .chk input{width:16px;height:16px;accent-color:#16A34A}
  .nq-fsr-foot button{height:40px;border-radius:9px;padding:0 13px;font-size:12.5px;font-weight:700;cursor:pointer;border:1px solid #004AAD}
  .nq-fsr-foot .grn{background:#16A34A;border-color:#16A34A;color:#fff;flex:1 1 200px}
  .nq-fsr-foot .pri{background:#004AAD;color:#fff;flex:1 1 135px}
  .nq-fsr-foot .sec{background:#fff;color:#004AAD}
  #nq-fsr-sig-modal{position:fixed;inset:0;z-index:2147483500;background:rgba(15,23,42,.75);display:none;align-items:center;justify-content:center;padding:14px}
  #nq-fsr-sig-modal .box{background:#fff;border-radius:14px;padding:14px;width:min(520px,100%);text-align:center}
  #nq-fsr-sig-modal canvas{width:100%;height:200px;border:2px solid #004AAD;border-radius:9px;background:#FAFAFA;touch-action:none}
  `;
    document.head.appendChild(css);
  }

  let toast = document.getElementById('nq-toast');
  if (!toast) {
    toast = document.createElement('div');
    toast.id = 'nq-toast';
    document.body.appendChild(toast);
  }
  const say = (m, ms = 2000) => {
    toast.textContent = m;
    toast.style.display = 'block';
    clearTimeout(say.t);
    say.t = setTimeout(() => { toast.style.display = 'none'; }, ms);
  };

  /* =====================================================================
     5. SIDEBAR MENU ITEM "NOC Dashboard"
     ===================================================================== */
  function mountNav() {
    if (document.getElementById('nq-nav')) return;
    const lis = [...document.querySelectorAll('li')];
    const compLi = lis.find(l => l.textContent.trim() === 'Complaints' && l.querySelector('a'));
    const tmpl = lis.find(l => l.textContent.trim() === 'Approvals' && l.querySelector('a')) || compLi;
    if (!compLi || !tmpl) return;
    const li = tmpl.cloneNode(true);
    li.id = 'nq-nav';
    li.className = String(tmpl.className).replace(/active/gi, 'x');
    const a = li.querySelector('a');
    if (a) {
      a.removeAttribute('href');
      a.style.cursor = 'pointer';
    }
    const sp = [...li.querySelectorAll('span')].find(s => s.textContent.trim());
    if (sp) sp.textContent = 'NOC Dashboard';
    const ic = li.querySelector('svg,img');
    if (ic) {
      ic.outerHTML = `<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" style="flex:none"><rect x="3" y="3" width="7" height="9" rx="1.5"/><rect x="14" y="3" width="7" height="5" rx="1.5"/><rect x="14" y="12" width="7" height="9" rx="1.5"/><rect x="3" y="16" width="7" height="5" rx="1.5"/></svg>`;
    }
    li.addEventListener('click', e => {
      e.preventDefault();
      e.stopPropagation();
      if (onComplaints()) { setView('noc'); return; }
      sessionStorage.setItem(VIEWKEY, 'noc');
      view = 'noc';
      const link = compLi.querySelector('a');
      if (link) link.click();
      else location.href = '/Complaints';
    }, true);
    compLi.after(li);
  }

  function paintNav() {
    const li = document.getElementById('nq-nav');
    if (!li) return;
    li.classList.toggle('nq-nav-active', onComplaints() && view === 'noc');
    document.body.classList.toggle('nq-noc-on', onComplaints() && view === 'noc');
  }

  /* =====================================================================
     6. MOUNT INSIDE COMPLAINTS PAGE + LIVE FILTERS BAR
     ===================================================================== */
  const root = document.createElement('div');
  root.className = 'nq';
  root.id = 'nq-root';
  root.innerHTML = `
    <div class="nq-tabs">
      <div class="nq-tab" data-view="complaints">Complaints</div>
      <div class="nq-tab" data-view="noc">NOC Dashboard <span class="nq-badge" id="nq-tbadge"></span></div>
    </div>
    <div id="nq-strip" class="nq-strip"></div>
    <section id="nq-live-filterbar" class="nq-livebar" aria-label="Live complaint filters">
      <div class="nq-livebar-head">
        <span class="nq-livebar-title">CRITICAL FILTERS</span>
        <span class="nq-livebar-hint">Quick access to live Cristalina filters</span>
        <span class="nq-livebar-actions">
          <button type="button" id="nq-live-toggle">Show Chips</button>
          <button type="button" data-live-filter="__all">More Filters</button>
          <button type="button" data-live-filter="__reset">Reset</button>
        </span>
      </div>
      <div class="nq-livechips" id="nq-livechips"></div>
    </section>
    <div id="nq-noc"></div>`;

  const LIVE_FILTERS = [
    'Parent Account', 'Account Name', 'Complaint Type', 'Complaint Sub-type',
    'Country', 'Zone', 'State', 'City', 'Assigned Engineer', 'Assigned ASP', 'ASP Engineer',
    'Charger Type', 'Charger SKU', 'RCA Type', 'Update Sub-type', 'Resolution Type',
    'Visit Done', 'Part Replaced', 'DOA', 'On-hold', 'Priority', 'Ticket Raised On',
    'Source System', 'Age (in days)'
  ];

  function buildLiveFilterBar() {
    const box = root.querySelector('#nq-livechips');
    if (!box) return;
    box.innerHTML = LIVE_FILTERS.map(name =>
      `<button type="button" class="nq-livechip" data-live-filter="${esc(name)}">${esc(name)}</button>`
    ).join('');
  }

  function visibleMoreFiltersButton() {
    return [...document.querySelectorAll('button,[role="button"]')].find(b =>
      !b.closest('#nq-root') &&
      /more\s*filters/i.test((b.innerText || b.textContent || '').trim()) &&
      b.getClientRects().length
    );
  }

  function findLiveFilterSection(name) {
    const normText = v => String(v || '').replace(/\s+/g, ' ').trim().toLowerCase().replace(/:$/, '');
    const wanted = normText(name);
    const candidates = [...document.querySelectorAll('label, p, span, h1, h2, h3, h4, div')]
      .filter(el => !el.closest('#nq-root') && el.getClientRects().length && normText(el.textContent) === wanted);
    if (!candidates.length) return null;
    candidates.sort((a, b) => (a.children.length - b.children.length) || (a.getBoundingClientRect().height - b.getBoundingClientRect().height));
    let el = candidates[0];
    for (let i = 0; i < 5 && el.parentElement; i++) {
      const p = el.parentElement;
      if (p.querySelector('input,select,[role="combobox"],[aria-haspopup="listbox"]') || p.querySelector('button')) return p;
      el = p;
    }
    return candidates[0];
  }

  async function openLiveFilter(name) {
    const b = visibleMoreFiltersButton();
    if (name === '__reset') {
      if (b) {
        document.body.classList.add('nq-silent-ui');
        try {
          b.click();
          await sleep(160);
          const reset = [...document.querySelectorAll('button,[role="button"]')]
            .find(x => !x.closest('#nq-root') && /^reset$/i.test((x.innerText || x.textContent || '').trim()) && x.getClientRects().length);
          if (reset) reset.click();
          await sleep(120);
          const bd = document.querySelector('.MuiBackdrop-root');
          if (bd) bd.click();
        } finally {
          document.body.classList.remove('nq-silent-ui');
        }
        say('Filters reset');
      }
      return;
    }
    if (b) b.click();
    if (name === '__all') return;
    for (let i = 0; i < 20; i++) {
      await sleep(90);
      const target = findLiveFilterSection(name);
      if (target) {
        document.querySelectorAll('.nq-live-target').forEach(x => x.classList.remove('nq-live-target'));
        target.classList.add('nq-live-target');
        target.scrollIntoView({ behavior: 'smooth', block: 'center' });
        setTimeout(() => target.classList.remove('nq-live-target'), 2400);
        return;
      }
    }
    say(`Opened filters · locate "${name}"`);
  }

  let host = null;
  function findHost() {
    const grid = document.querySelector('.ag-root-wrapper');
    if (!grid) return null;
    const metric = document.querySelector('[class*="MetricCard_metricCard"]');
    let n = metric || grid;
    while (n.parentElement && !n.parentElement.contains(grid)) n = n.parentElement;
    return n.parentElement ? { parent: n.parentElement, first: n } : null;
  }

  function mount() {
    if (!onComplaints()) return false;
    if (root.isConnected) return true;
    const h = findHost();
    if (!h) return false;
    host = h.parent;
    host.insertBefore(root, h.first);
    buildNoc();
    buildLiveFilterBar();
    return true;
  }

  function setView(v) {
    view = v;
    openMultiKey = '';
    sessionStorage.setItem(VIEWKEY, v);
    applyView();
    render();
    paintNav();
    if (v === 'noc') root.scrollIntoView({ block: 'start' });
  }

  function applyView() {
    if (!host) return;
    const mobile = isMobileMode();
    [...host.children].forEach(ch => { if (ch !== root) ch.classList.toggle('nq-hide', view === 'noc'); });
    root.querySelectorAll('.nq-tab').forEach(t => t.classList.toggle('on', t.dataset.view === view));
    root.querySelector('#nq-strip').classList.toggle('nq-hide', view === 'noc');
    root.querySelector('#nq-live-filterbar').classList.toggle('nq-hide', view !== 'complaints');
    const chipsBox = root.querySelector('#nq-livechips');
    const toggleBtn = root.querySelector('#nq-live-toggle');
    if (chipsBox) chipsBox.classList.toggle('nq-hide', mobile && !liveBarExpanded);
    if (toggleBtn) {
      toggleBtn.classList.toggle('nq-hide', !mobile);
      toggleBtn.textContent = liveBarExpanded ? 'Hide Chips' : 'Filters';
    }
    root.querySelector('#nq-noc').classList.toggle('nq-hide', view !== 'noc');
  }

  /* =====================================================================
     7. NOC VIEW SKELETON (Mobile-First + Full Desktop)
     ===================================================================== */
  function buildNoc() {
    root.querySelector('#nq-noc').innerHTML = `
      <div class="nq-head">
        <div><div class="nq-title">NOC Dashboard</div><div class="nq-sub" id="nq-src"></div></div>
        <span class="nq-grow"></span>
        <button class="nq-btn pri" id="nq-scan">Refresh Data</button>
      </div>
      <div class="nq-head">
        <input id="nq-q" type="search" placeholder="Search ID, station, engineer, city…" style="width:240px">
        <button class="nq-btn sec" id="nq-filter-toggle">Filters</button>
        <button class="nq-btn" id="nq-copy">Share WA</button>
        <button class="nq-btn" id="nq-csv">CSV</button>
        <button class="nq-btn sec" id="nq-more-toggle">Tools ▾</button>
      </div>
      <div id="nq-tools-drawer" class="nq-head nq-hide" style="background:#fff;border:1px solid #EDF0F5;border-radius:12px;padding:8px 10px">
        <div class="nq-chipsel" id="nq-st">${Object.keys(ST_LABEL).map(s => `<span data-st="${s}">${ST_LABEL[s]}</span>`).join('')}</div>
        <select id="nq-auto" title="Auto refresh">
          <option value="0">Auto refresh: Off</option>
          <option value="5">Every 5 min</option>
          <option value="10">Every 10 min</option>
          <option value="15">Every 15 min</option>
          <option value="30">Every 30 min</option>
        </select>
        <button class="nq-btn sec" id="nq-xl">Copy Table</button>
        <button class="nq-btn sec" id="nq-list">Full List</button>
        <button class="nq-btn sec" id="nq-lay">NOC Columns</button>
      </div>
      <div id="nq-filter-drawer" class="nq-hide">
        <div id="nq-global-filters" class="nq-head" style="gap:7px;margin:0 0 8px"></div>
        <div class="nq-qf" id="nq-qf"></div>
      </div>
      <div class="nq-progress nq-hide" id="nq-pw"><i id="nq-pb"></i></div>
      <div class="nq-msg" id="nq-msg"></div>
      <div class="nq-subtabs" id="nq-subtabs">
        <div class="nq-subtab" data-mtab="queue">Action Queue</div>
        <div class="nq-subtab" data-mtab="analytics">Analytics</div>
        <div class="nq-subtab" data-mtab="matrix">Plan Matrix</div>
      </div>
      <div class="nq-kpis" id="nq-kpis"></div>
      <div class="nq-filters" id="nq-chips"></div>
      <div class="nq-grid" id="nq-panels"></div>`;
    root.querySelector('#nq-auto').value = String(pref.auto);
  }

  /* =====================================================================
     8. DATA PIPELINE & LAZY-RENDERED INLINE MULTI-SELECTS
     ===================================================================== */
  const KPIS = [
    ['all', 'Total', C.blue, r => true],
    ['planned', 'Planned', C.green, r => r.planStatus !== 'No Plan'],
    ['noplan', 'No Plan', C.amber, r => r.planStatus === 'No Plan'],
    ['age7', 'Age 7+ Days', C.amber, r => r.ageDays >= 7],
    ['today', 'Due Today', C.amber, r => r.planStatus === 'Due Today'],
    ['passed', 'Passed Plan', C.red, r => r.over],
    ['passed7', 'Passed > 7 Days', C.red, r => r.over && r.late > 7],
    ['noeng', 'No Statiq ER', C.red, r => r.engBlank],
    ['noasp', 'No ASP ER', C.purple, r => r.aspBlank],
    ['both', 'No ER & No ASP', C.red, r => r.engBlank && r.aspBlank],
    ['crit', 'Critical / High', C.orange, r => /critical|high/i.test(r.prio)],
    ['hold', 'On Hold', C.purple, r => r.onHold],
    ['new', 'New Since Refresh', C.green, r => r.isNew]
  ];
  const STRIP = ['passed', 'today', 'noplan', 'noeng', 'noasp', 'hold', 'new'];
  const kpiFn = k => (KPIS.find(x => x[0] === k) || KPIS[0])[3];
  const selected = v => Array.isArray(v) ? v : (v ? [v] : []);
  const toggleSelected = (a, v) => a.includes(v) ? a.filter(x => x !== v) : [...a, v];
  const hasAny = (sel, value) => !sel || !sel.length || sel.includes(value);

  function rawAll() {
    if (mode === 'scan' && store.size) {
      const k = `scan|${dataEpoch}|${store.size}`;
      if (k !== cachedRawKey) {
        cachedRawKey = k;
        cachedRawList = [...store.values()];
      }
      return cachedRawList;
    }
    const gr = gridRows() || [];
    return gr.map(norm);
  }

  function base() {
    const raw = rawAll();
    const k = `${mode}|${dataEpoch}|${raw.length}|${pref.st.join(',')}|${pref.zone.join(',')}|${pref.state.join(',')}|${pref.dept.join(',')}`;
    if (mode === 'scan' && k === cachedBaseKey) return cachedBaseList;
    const dayStart = today0(), nowMs = Date.now();
    const res = raw.map(x => enrich({ ...x }, dayStart, nowMs)).filter(r =>
      pref.st.includes(r.status) &&
      hasAny(pref.zone, r.zone) &&
      hasAny(pref.state, r.state) &&
      hasAny(pref.dept, r.dept)
    );
    if (mode === 'scan') {
      cachedBaseKey = k;
      cachedBaseList = res;
    }
    return res;
  }

  function fkey(r, k) {
    return k === 'eng' ? (r.engBlank ? '(Unassigned)' : r.eng) :
      k === 'asp' ? (r.aspBlank ? '(Unassigned)' : r.asp) :
      k === 'aspCo' ? (cell(r.aspCo) || cell(r.vendor) || '(Unassigned)') :
      (isBlank(r[k]) ? '-' : r[k]);
  }

  function applyFilters(rows, skip) {
    const activeEntries = Object.entries(filters).filter(([k, vals]) => k !== skip && selected(vals).length > 0);
    if (!activeEntries.length && !q) return rows;
    return rows.filter(r => {
      if (q && !r.blob.includes(q)) return false;
      for (let i = 0; i < activeEntries.length; i++) {
        const [k, vals] = activeEntries[i];
        if (!hasAny(selected(vals), fkey(r, k))) return false;
      }
      return true;
    });
  }

  function group(rows, keyFn, order) {
    const m = {};
    for (let i = 0; i < rows.length; i++) {
      const r = rows[i];
      const k = keyFn(r) || '-';
      let a = m[k];
      if (!a) a = m[k] = { k, t: 0, p: 0, d: 0, n: 0 };
      a.t++;
      if (r.over) a.p++;
      if (r.planStatus === 'Due Today') a.d++;
      if (r.planStatus === 'No Plan') a.n++;
    }
    const arr = Object.values(m);
    if (order) arr.sort((a, b) => order.indexOf(a.k) - order.indexOf(b.k));
    else arr.sort((a, b) => b.t - a.t || a.k.localeCompare(b.k));
    return arr;
  }

  const FNAME = {
    chargerType: 'Charger Type', cpo: 'CPO', eng: 'Statiq Engineer',
    asp: 'ASP Engineer', planStatus: 'Plan Status', aging: 'Aging',
    city: 'City', sub: 'Sub-type', dept: 'Department', prio: 'Priority',
    oem: 'OEM / Parent Account', account: 'Account', type: 'Complaint Type',
    aspCo: 'ASP Company', pday: 'Plan Day', state: 'State'
  };
  const QF = ['chargerType', 'oem', 'account', 'cpo', 'type', 'sub', 'city', 'eng', 'aspCo', 'asp', 'prio', 'planStatus', 'aging'];

  // Lazy menu cache so closed filters render 0 option DOM nodes!
  const msOptionStore = {};
  function renderMsMenuContent(key) {
    const meta = msOptionStore[key];
    if (!meta) return '';
    const { title, values, chosen, counts } = meta;
    const vals = selected(chosen);
    const options = values.map(v =>
      `<label class="nq-ms-opt"><input type="checkbox" data-ms-opt="${esc(key)}" value="${esc(v)}" ${vals.includes(v) ? 'checked' : ''}><span>${esc(v)}</span><span style="margin-left:auto;color:${C.light}">${counts[v] == null ? '' : counts[v]}</span></label>`
    ).join('');
    return `<div class="nq-ms-tools"><button type="button" data-ms-all="${esc(key)}">Select all</button><button type="button" data-ms-none="${esc(key)}">Clear</button></div>
      <input class="nq-ms-search" type="search" placeholder="Search ${esc(title)}…" data-ms-search="${esc(key)}">
      <div class="nq-ms-options">${options || '<span class="nq-sub">No options available</span>'}</div>`;
  }

  function multiSelect(key, title, values, chosen, counts = {}) {
    msOptionStore[key] = { title, values, chosen, counts };
    const vals = selected(chosen), count = vals.length;
    const label = count ? `${title} · ${count} selected` : `All ${title}`;
    const isOpen = openMultiKey === key;
    return `<details class="nq-ms" data-ms="${esc(key)}" ${isOpen ? 'open' : ''}><summary title="${esc(label)}">${esc(label)}</summary>
      <div class="nq-ms-menu">${isOpen ? renderMsMenuContent(key) : ''}</div></details>`;
  }

  function panel(title, field, arr, cols) {
    const max = Math.max(1, ...arr.map(a => a.t));
    const H = { t: 'Tickets', p: 'Passed', d: 'Today', n: 'No Plan' };
    return `<div class="nq-panel"><h4>${title}</h4><div class="sc"><table>
      <tr><th>${FNAME[field] || title}</th>${cols.map(c => `<th style="text-align:right">${H[c]}</th>`).join('')}</tr>
      ${arr.map(a => `<tr class="f ${selected(filters[field]).includes(a.k) ? 'sel' : ''}" data-f="${field}" data-v="${esc(a.k)}">
        <td class="bar" title="${esc(a.k)}"><i style="width:${(a.t / max * 100).toFixed(1)}%"></i><span>${a.k === '(Unassigned)' || a.k === '-' ? '<em class="bl">' + esc(a.k) + '</em>' : esc(field === 'dept' ? pretty(a.k) : a.k)}</span></td>
        ${cols.map(c => `<td class="n ${c === 'p' && a.p ? 'late' : ''}">${a[c]}</td>`).join('')}</tr>`).join('') || '<tr><td class="bl">No data</td></tr>'}
    </table></div></div>`;
  }

  function planMatrix(v) {
    const t = today0(), days = [];
    for (let i = 2; i <= 6; i++) days.push(fmtD(new Date(t + i * 86400000)).slice(0, 6));
    const cols = ['Overdue', 'Today', 'Tomorrow', ...days, 'Later', 'No Plan'];
    const m = {}, tot = {};
    v.forEach(r => {
      const e = fkey(r, 'eng');
      (m[e] = m[e] || {})[r.pday] = (m[e][r.pday] || 0) + 1;
      tot[r.pday] = (tot[r.pday] || 0) + 1;
    });
    const engs = Object.keys(m).sort((a, b) =>
      ((m[b].Overdue || 0) - (m[a].Overdue || 0)) ||
      (Object.values(m[b]).reduce((x, y) => x + y, 0) - Object.values(m[a]).reduce((x, y) => x + y, 0))
    );
    const cls = c => c === 'Overdue' ? 'late' : c === 'Today' ? 'today' : c === 'No Plan' ? 'bl' : '';
    const td = (e, c, n) => n
      ? `<td class="n mx ${cls(c)} ${selected(filters.eng).includes(e) && selected(filters.pday).includes(c) ? 'sel' : ''}" data-mx-e="${esc(e)}" data-mx-d="${esc(c)}">${n}</td>`
      : '<td class="n z">·</td>';
    return `<div class="nq-panel nq-wide"><h4>Planned Date × Statiq Engineer <span class="nq-sub" style="font-weight:400">Tap any count to inspect</span></h4>
      <div class="sc" style="max-height:360px"><table class="nq-mx">
      <tr><th>Statiq Engineer</th>${cols.map(c => `<th style="text-align:right">${c}</th>`).join('')}<th style="text-align:right">Total</th></tr>
      <tr class="tot"><td><b>All engineers</b></td>${cols.map(c => td('', c, tot[c] || 0)).join('')}<td class="n"><b>${v.length}</b></td></tr>
      ${engs.map(e => `<tr><td title="${esc(e)}">${e === '(Unassigned)' ? '<em class="bl">(Unassigned)</em>' : esc(e)}</td>${cols.map(c => td(e, c, m[e][c] || 0)).join('')}<td class="n"><b>${Object.values(m[e]).reduce((x, y) => x + y, 0)}</b></td></tr>`).join('')}
      </table></div></div>`;
  }

  function mobileCard(r) {
    const cls = r.over ? 'ovr' : (r.planStatus === 'Due Today' ? 'tod' : '');
    const stText = ST_LABEL[r.status] || pretty(r.status);
    const planPill = r.over
      ? `<span class="nq-mcard-pill red">Overdue ${r.late}d</span>`
      : r.planStatus === 'Due Today'
        ? `<span class="nq-mcard-pill amb">Due Today</span>`
        : r.planFmt
          ? `<span class="nq-mcard-pill grn">${esc(r.planFmt)}</span>`
          : `<span class="nq-mcard-pill amb">No Plan</span>`;
    const phone = String(r.custNo || '').replace(/[^\d+]/g, '');
    const waText = encodeURIComponent(
      `*Ticket #${r.id}* (${stText})\nCharger: ${r.charger || '-'}\nStation: ${r.station || r.city || '-'}\nProblem: ${r.problem || '-'}\nStatiq ER: ${r.eng || 'Unassigned'} | Plan: ${r.planFmt || 'No plan'}\nRemarks: ${r.why || '-'}`
    );
    return `<div class="nq-mcard ${cls}">
      <div class="nq-mcard-top">
        <span class="nq-mcard-id" data-id="${esc(r.id)}">#${esc(r.id)}</span>
        ${r.isNew ? '<span class="new">NEW</span>' : ''}
        <span class="nq-mcard-pill">${esc(stText)}</span>
        ${planPill}
        ${r.onHold ? '<span class="nq-mcard-pill pur">On Hold</span>' : ''}
        <span class="nq-grow"></span>
        <span class="nq-mcard-pill">${r.ageDays}d old</span>
      </div>
      <div class="nq-mcard-title">${esc(cell(r.charger) || cell(r.station) || 'Charger')} ${!isBlank(r.cin) ? `<span style="color:${C.muted};font-weight:500">· ${esc(r.cin)}</span>` : ''}</div>
      <div class="nq-mcard-sub">${esc([cell(r.station), cell(r.city), cell(r.cpo)].filter(Boolean).join(' · ') || '-')}</div>
      ${!isBlank(r.problem) ? `<div class="nq-mcard-prob">${esc(r.problem)}</div>` : ''}
      <div class="nq-mcard-meta">
        <span>ER: <b>${esc(cell(r.eng) || 'Unassigned')}</b></span>
        <span>ASP: <b>${esc(cell(r.asp) || cell(r.aspCo) || 'Unassigned')}</b></span>
        ${!isBlank(r.why) ? `<span style="color:${C.red}">${esc(r.why)}</span>` : ''}
      </div>
      <div class="nq-mcard-act">
        <button type="button" class="open-btn" data-id="${esc(r.id)}">Open</button>
        <button type="button" data-csms-q="${esc(cell(r.cin) || cell(r.charger))}" data-csms-id="${esc(r.id)}" style="border-color:#BFDBFE;background:#EFF6FF;color:#1D4ED8">CSMS</button>
        <button type="button" data-cp="${esc(r.id)}">Copy</button>
        ${phone.length >= 7 ? `<a href="tel:${esc(phone)}">Call</a>` : ''}
        <a class="wa-btn" href="https://wa.me/?text=${waText}">WA</a>
      </div>
    </div>`;
  }

  /* =====================================================================
     9. RENDER & ANDROID TELEMETRY SYNC
     ===================================================================== */
  function reportSnapshotToAndroid(b, fromScan) {
    if (!hasBridge() || typeof window.AndroidBridge.onNocSnapshot !== 'function') return;
    let overdueCount = 0, dueTodayCount = 0, criticalCount = 0, noEngCount = 0;
    const newTicketIds = [], topOverdue = [];
    for (let i = 0; i < b.length; i++) {
      const r = b[i];
      if (r.over) {
        overdueCount++;
        if (topOverdue.length < 5) {
          topOverdue.push({
            id: r.id,
            station: r.station || r.city || r.charger,
            lateDays: r.late || 0,
            eng: r.eng || 'Unassigned'
          });
        }
      }
      if (r.planStatus === 'Due Today') dueTodayCount++;
      if (/critical|high/i.test(r.prio)) criticalCount++;
      if (r.engBlank) noEngCount++;
      if (r.isNew && newTicketIds.length < 10) newTicketIds.push(r.id);
    }
    const newCount = newTicketIds.length;
    const sig = `${fromScan ? '1' : '0'}|${b.length}|${overdueCount}|${newCount}|${newTicketIds.join(',')}|${view}`;
    if (!fromScan && sig === lastReportedSnapshotKey) return;
    lastReportedSnapshotKey = sig;
    try {
      window.AndroidBridge.onNocSnapshot(JSON.stringify({
        fromScan: !!fromScan,
        mode,
        view,
        totalOpen: b.length,
        overdueCount,
        dueTodayCount,
        criticalCount,
        noEngCount,
        newCount,
        newTicketIds,
        topOverdue,
        scannedAt: scannedAt || Date.now()
      }));
    } catch (e) {}
  }

  function render() {
    if (!mount()) return;
    applyView();
    const mobile = isMobileMode();
    const all = rawAll();
    const b = base(), fb = applyFilters(b);
    const updated = scannedAt ? new Date(scannedAt).toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' }) : '';
    const src = (mode === 'scan' && store.size)
      ? `Updated ${updated} · ${store.size} open`
      : `Current page · tap Refresh Data`;
    root.querySelector('#nq-tbadge').textContent = (mode === 'scan' && store.size) ? b.filter(r => r.over).length : '';

    reportSnapshotToAndroid(b, false);

    root.querySelector('#nq-strip').innerHTML = STRIP.map(k => {
      const [, l, c, fn] = KPIS.find(x => x[0] === k);
      return `<div class="nq-pill" data-go="${k}"><span class="nq-dot" style="background:${c}"></span>${l}<b>${b.filter(fn).length}</b></div>`;
    }).join('') + `<span class="nq-meta">NOC · ${pref.zone.length ? pref.zone.join(', ') : 'All zones'} · ${src}</span>`;

    if (view !== 'noc') { paintGrid(); return; }

    // Update toggle buttons & sub-tabs
    const activeFilterCount = Object.keys(filters).length + pref.zone.length + pref.state.length + pref.dept.length;
    const fBtn = root.querySelector('#nq-filter-toggle');
    if (fBtn) {
      fBtn.textContent = activeFilterCount ? `Filters (${activeFilterCount})` : 'Filters';
      fBtn.classList.toggle('on', mobileFiltersOpen || !mobile);
    }
    const fDrawer = root.querySelector('#nq-filter-drawer');
    if (fDrawer) fDrawer.classList.toggle('nq-hide', mobile && !mobileFiltersOpen);

    const tDrawer = root.querySelector('#nq-tools-drawer');
    const mBtn = root.querySelector('#nq-more-toggle');
    if (tDrawer) tDrawer.classList.toggle('nq-hide', mobile && !mobileMoreOpen);
    if (mBtn) {
      mBtn.classList.toggle('nq-hide', !mobile);
      mBtn.classList.toggle('on', mobileMoreOpen);
    }

    root.querySelectorAll('[data-mtab]').forEach(el => {
      el.classList.toggle('on', el.dataset.mtab === mobileTab);
    });

    root.querySelector('#nq-src').textContent =
      `${pref.zone.length ? pref.zone.join(', ') : 'All zones'}${pref.state.length ? ' · ' + pref.state.join(', ') : ''} · ${src}${pref.auto ? ' · auto ' + pref.auto + 'm' : ''}`;

    root.querySelectorAll('[data-st]').forEach(s => s.classList.toggle('on', pref.st.includes(s.dataset.st)));
    root.querySelector('#nq-lay').classList.toggle('on', pref.layout);
    root.querySelector('#nq-list').classList.toggle('on', showList);

    // Only build global & quick filter DOM when drawer is visible (massive speedup on mobile!)
    if (!mobile || mobileFiltersOpen) {
      const zones = [...new Set(all.map(r => r.zone).filter(z => !isBlank(z)))].sort();
      const states = [...new Set(all.filter(r => !pref.zone.length || pref.zone.includes(r.zone)).map(r => r.state).filter(z => !isBlank(z)))].sort();
      const depts = [...new Set(all.map(r => r.dept).filter(z => !isBlank(z)))].sort();

      root.querySelector('#nq-global-filters').innerHTML =
        multiSelect('pref-zone', 'Zones', zones, pref.zone) +
        multiSelect('pref-state', 'States', states, pref.state) +
        multiSelect('pref-dept', 'Departments', depts, pref.dept);

      root.querySelector('#nq-qf').innerHTML = QF.map(k => {
        const pool = applyFilters(b, k), cnt = {};
        for (let i = 0; i < pool.length; i++) {
          const val = fkey(pool[i], k);
          cnt[val] = (cnt[val] || 0) + 1;
        }
        const opts = Object.keys(cnt).sort((a, c) => cnt[c] - cnt[a]);
        selected(filters[k]).forEach(val => { if (!opts.includes(val)) opts.unshift(val); });
        return `<div class="nq-qfi ${selected(filters[k]).length ? 'on' : ''}"><span>${FNAME[k]}</span>${multiSelect(k, FNAME[k], opts, filters[k], cnt)}</div>`;
      }).join('');
    }

    // KPI cards (shown in Queue tab on mobile, always on desktop)
    const kpisEl = root.querySelector('#nq-kpis');
    if (!mobile || mobileTab === 'queue') {
      kpisEl.classList.remove('nq-hide');
      kpisEl.innerHTML = KPIS.map(([k, l, c, fn]) =>
        `<div class="nq-card ${kpi === k ? 'on' : ''}" data-k="${k}"><div class="l"><span class="nq-dot" style="background:${c}"></span>${l}</div><div class="v">${fb.filter(fn).length}</div></div>`
      ).join('');
    } else {
      kpisEl.classList.add('nq-hide');
    }

    const v = fb.filter(kpiFn(kpi));
    lastView = v;

    const chips = Object.entries(filters).map(([k, vals]) =>
      `<span class="nq-fchip" data-x="${k}">${FNAME[k] || k}: ${esc(selected(vals).join(', '))} ✕</span>`
    );
    [['Zone', pref.zone, 'pref-zone'], ['State', pref.state, 'pref-state'], ['Department', pref.dept, 'pref-dept']].forEach(([name, vals, key]) => {
      if (vals.length) chips.push(`<span class="nq-fchip" data-pref-clear="${key}">${name}: ${esc(vals.join(', '))} ✕</span>`);
    });
    if (kpi !== 'all') chips.unshift(`<span class="nq-fchip" data-xk="1">${KPIS.find(x => x[0] === kpi)[1]} ✕</span>`);
    root.querySelector('#nq-chips').innerHTML = chips.length
      ? chips.join('') + `<span class="nq-fchip clear" data-clear="1">Clear all</span>`
      : '';

    const top = v.slice().sort((a, b2) => b2.score - a.score).slice(0, pref.topN);
    const sv = (r, k) => k === 'score' ? r.score : VIEW[+k][0] === 'Planned Date' ? (r.late == null ? null : -r.late) : VIEW[+k][1](r);
    const listRows = showList ? v.slice().sort((a, b2) => {
      let x = sv(a, sortKey), y = sv(b2, sortKey);
      if (x === '' || x == null) x = -1e9;
      if (y === '' || y == null) y = -1e9;
      return (x > y ? 1 : x < y ? -1 : 0) * sortDir;
    }) : [];

    const row = r => `<tr class="${r.over ? 'ovr' : ''}">${VIEW.map(([h, fn], i) => {
      const val = cell(fn(r));
      if (i === 0) return `<td><span class="lnk" data-id="${esc(val)}" title="Open complaint">${esc(val)}</span><span class="cp" data-cp="${esc(val)}" title="Copy ID">⧉</span>${r.isNew ? '<span class="new">NEW</span>' : ''}</td>`;
      if (h === 'Planned Date') return `<td class="${r.over ? 'late' : ''}">${val ? esc(val) : '<em class="bl">No plan</em>'}</td>`;
      if (h === 'Remarks') return `<td class="why" title="${esc(val)}">${esc(val)}</td>`;
      if (h === 'ER Planned Below Schedule') return `<td class="${r.over ? 'late' : ''}">${esc(val)}</td>`;
      return `<td class="${typeof fn(r) === 'number' ? 'n' : ''}" title="${esc(val)}">${esc(val)}</td>`;
    }).join('')}</tr>`;

    const HEAD = sortable => `<tr>${VIEW.map(([h], i) =>
      `<th ${sortable ? `data-sort="${i}"` : ''}>${h}${sortable && sortKey === String(i) ? (sortDir > 0 ? ' ▲' : ' ▼') : ''}</th>`
    ).join('')}</tr>`;

    const panelsEl = root.querySelector('#nq-panels');

    if (mobile) {
      if (mobileTab === 'analytics') {
        panelsEl.innerHTML =
          panel('CPO Wise', 'cpo', group(v, r => r.cpo), ['t', 'p']) +
          panel('Statiq Engineer', 'eng', group(v, r => fkey(r, 'eng')), ['t', 'p', 'd', 'n']) +
          panel('ASP Engineer', 'asp', group(v, r => fkey(r, 'asp')), ['t', 'p']) +
          panel('Plan Status', 'planStatus', group(v, r => r.planStatus, ['Passed', 'Due Today', 'Upcoming', 'No Plan']), ['t']) +
          panel('Ticket Aging', 'aging', group(v, r => r.aging, ['0-2 days', '3-7 days', '8-15 days', '16-30 days', '30+ days']), ['t', 'p']) +
          panel('City Wise', 'city', group(v, r => isBlank(r.city) ? '-' : r.city), ['t', 'p']) +
          panel('Issue Type', 'sub', group(v, r => r.sub || r.type || '-'), ['t', 'p']) +
          panel('Department', 'dept', group(v, r => isBlank(r.dept) ? '-' : r.dept), ['t', 'p', 'd', 'n']) +
          panel('Priority', 'prio', group(v, r => r.prio || '-', ['Critical', 'High', 'Medium', 'Low', '-']), ['t', 'p']);
      } else if (mobileTab === 'matrix') {
        panelsEl.innerHTML = planMatrix(v);
      } else {
        const displayRows = showList ? listRows.slice(0, 250) : top;
        const queueHeader = `<div class="nq-panel nq-wide"><h4>Action Queue · ${showList ? `All (${listRows.length})` : `Top`}
          <select id="nq-topn" style="height:28px">${[10, 25, 50, 100].map(n => `<option ${pref.topN === n ? 'selected' : ''}>${n}</option>`).join('')}</select>
          <span class="nq-grow"></span>
          <button type="button" class="nq-btn sec" id="nq-card-mode" style="height:28px;padding:0 10px;font-size:11px">${mobileCardMode ? 'Table View' : 'Card View'}</button>
        </h4>`;
        if (mobileCardMode) {
          panelsEl.innerHTML = queueHeader +
            `<div class="nq-mcards">${displayRows.map(mobileCard).join('') || '<div class="bl" style="padding:16px;text-align:center">Nothing pending in current filter</div>'}</div></div>`;
        } else {
          panelsEl.innerHTML = queueHeader +
            `<div class="sc" style="max-height:520px"><table class="nq-action-table">${HEAD(showList)}${displayRows.map(row).join('') || '<tr><td class="bl">Nothing pending</td></tr>'}</table></div></div>`;
        }
      }
      return;
    }

    // Desktop Mode renders complete all-in-one NOC Dashboard
    panelsEl.innerHTML =
      planMatrix(v) +
      panel('CPO Wise', 'cpo', group(v, r => r.cpo), ['t', 'p']) +
      panel('Statiq Engineer', 'eng', group(v, r => fkey(r, 'eng')), ['t', 'p', 'd', 'n']) +
      panel('ASP Engineer', 'asp', group(v, r => fkey(r, 'asp')), ['t', 'p']) +
      panel('Plan Status', 'planStatus', group(v, r => r.planStatus, ['Passed', 'Due Today', 'Upcoming', 'No Plan']), ['t']) +
      panel('Ticket Aging', 'aging', group(v, r => r.aging, ['0-2 days', '3-7 days', '8-15 days', '16-30 days', '30+ days']), ['t', 'p']) +
      panel('City Wise', 'city', group(v, r => isBlank(r.city) ? '-' : r.city), ['t', 'p']) +
      panel('Issue Type', 'sub', group(v, r => r.sub || r.type || '-'), ['t', 'p']) +
      panel('Department', 'dept', group(v, r => isBlank(r.dept) ? '-' : r.dept), ['t', 'p', 'd', 'n']) +
      panel('Priority', 'prio', group(v, r => r.prio || '-', ['Critical', 'High', 'Medium', 'Low', '-']), ['t', 'p']) +
      `<div class="nq-panel nq-wide"><h4>Action Queue · Top
          <select id="nq-topn" style="height:28px">${[10, 25, 50, 100].map(n => `<option ${pref.topN === n ? 'selected' : ''}>${n}</option>`).join('')}</select>
          <span class="nq-sub" style="font-weight:400">Plan passed → Due today → No engineer → No plan → Age</span></h4>
        <div class="sc" style="max-height:440px"><table class="nq-action-table">${HEAD(false)}${top.map(row).join('') || '<tr><td class="bl">Nothing pending</td></tr>'}</table></div></div>` +
      (showList ? `<div class="nq-panel nq-wide" id="nq-full"><h4>All Tickets in View (${listRows.length})</h4><div class="sc" style="max-height:520px"><table class="nq-action-table">${HEAD(true)}${listRows.slice(0, 1500).map(row).join('')}</table></div></div>` : '');
  }

  function paintGrid() {
    const rows = gridRows();
    if (!rows) return;
    const t = today0();
    document.querySelectorAll('.ag-center-cols-container .ag-row, .ag-pinned-left-cols-container .ag-row').forEach(el => {
      const r = rows[+el.getAttribute('row-index')];
      if (!r) return;
      const d = parseDate(rt(r.planned_date)), open = OPEN_ST.includes(statusOf(r.status));
      const late = d ? Math.round((t - new Date(d).setHours(0, 0, 0, 0)) / 86400000) : null;
      el.classList.toggle('nq-over', open && late > 0);
      el.classList.toggle('nq-today', open && late === 0);
      el.classList.toggle('nq-noeng', open && isBlank(rt(r.assigned_engineer)));
    });
  }

  /* =====================================================================
     10. FAST & SILENT DATA SCAN (No Filter Popup Flashing!)
     ===================================================================== */
  const btn = l => document.querySelector(`button[aria-label="${l}"]`);
  const firstId = () => {
    const r = gridRows();
    return r && r[0] ? rt(r[0].complaint_id) + '|' + r.length : '';
  };

  async function waitChange(prev) {
    for (let i = 0; i < 160; i++) {
      await sleep(80);
      const n = firstId();
      if (n && n !== prev && !document.querySelector('img[src*="data_loader"]')) return true;
    }
    return false;
  }

  const totalPages = () => {
    const n = [...document.querySelectorAll('button[aria-label^="Go to page"],button[aria-label^="page "]')]
      .map(b => +b.textContent.trim()).filter(Boolean);
    return n.length ? Math.max(...n) : 1;
  };

  async function trySize60() {
    if ((gridRows() || []).length >= 60) return;
    const lab = [...document.querySelectorAll('p,span,div')]
      .find(e => e.childElementCount === 0 && e.textContent.trim() === 'Showing');
    const sel = lab && lab.parentElement && lab.parentElement.querySelector('[role=combobox],[aria-haspopup=listbox],.MuiSelect-select');
    if (!sel) return;
    document.body.classList.add('nq-silent-ui');
    try {
      sel.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      await sleep(180);
      const opt = [...document.querySelectorAll('li[role=option],li')].find(li => li.textContent.trim() === '60');
      if (opt) {
        const p = firstId();
        opt.click();
        await waitChange(p);
      } else {
        const bd = document.querySelector('.MuiBackdrop-root');
        if (bd) bd.click();
      }
    } finally {
      document.body.classList.remove('nq-silent-ui');
    }
  }

  async function autoStatus() {
    const inp = [...document.querySelectorAll('input')].find(i => i.placeholder === 'Select Status');
    const cont = inp && inp.closest('[class*="MultipleSelectChips_list_container"]');
    if (!cont) return false;
    document.body.classList.add('nq-silent-ui');
    try {
      const list = cont.querySelector('[class*="selectList"]');
      const shown = () => list && getComputedStyle(list).display !== 'none';
      if (!shown()) { inp.click(); await sleep(220); }
      const want = /^(open|in progress|under observation)$/i;
      for (const li of [...cont.querySelectorAll('li')]) {
        const cb = li.querySelector('input[type=checkbox]');
        if (!cb) continue;
        if (want.test(li.textContent.trim()) !== cb.checked) {
          const p = firstId();
          cb.click();
          await waitChange(p);
          await sleep(100);
        }
      }
      document.body.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      document.body.click();
      await sleep(300);
      return true;
    } finally {
      document.body.classList.remove('nq-silent-ui');
    }
  }

  const msg = t => {
    const m = root.querySelector('#nq-msg');
    if (m) m.textContent = t;
  };

  async function scan() {
    if (scanning) { stopScan = true; return; }
    if (!mount()) return;
    if (drawerOpen()) { say('Close open complaint first, then Refresh'); return; }

    await trySize60();
    let pages = totalPages(), per = (gridRows() || []).length || 10;

    if (pages * per > 8000) {
      msg('Filtering Open / In Progress / Under Observation…');
      await autoStatus();
      await trySize60();
      await sleep(350);
      pages = totalPages();
      per = (gridRows() || []).length || 10;
    }

    if (pages * per > 8000) {
      msg(`Too many tickets (${pages} pages). Filter status to Open/In Progress/Under Observation first.`);
      return;
    }

    scanning = true;
    stopScan = false;
    const sb = root.querySelector('#nq-scan');
    if (sb) sb.textContent = 'Stop';
    root.querySelector('#nq-pw').classList.remove('nq-hide');

    const fresh = new Map();
    const f = btn('Go to first page');
    if (f && !f.disabled) {
      const p = firstId();
      f.click();
      await waitChange(p);
    }

    let page = 1;
    while (true) {
      (gridRows() || []).forEach(r => {
        const n = norm(r);
        if (n.id) fresh.set(n.id, n);
      });

      const pb = root.querySelector('#nq-pb');
      if (pb) pb.style.width = Math.min(100, page / pages * 100) + '%';
      msg(`Loading page ${page}/${pages} · ${fresh.size} tickets`);

      const nx = btn('Go to next page');
      if (stopScan || !nx || nx.disabled) break;

      const p = firstId();
      nx.click();
      if (!(await waitChange(p))) {
        msg('Page load slow — partial data loaded.');
        break;
      }
      page++;
    }

    const oldIds = new Set(store.keys());
    newIds = new Set(oldIds.size >= fresh.size * 0.5
      ? [...fresh.keys()].filter(id => !oldIds.has(id))
      : []);

    store = fresh;
    scannedAt = Date.now();
    mode = 'scan';
    invalidateDataCache();
    saveCache();

    const back = btn('Go to first page');
    if (back && !back.disabled) back.click();

    scanning = false;
    if (sb) sb.textContent = 'Refresh Data';
    root.querySelector('#nq-pw').classList.add('nq-hide');

    msg(`Updated ${new Date().toLocaleTimeString('en-IN')} · ${store.size} tickets · ${newIds.size} new`);
    if (newIds.size && oldIds.size) say(`${newIds.size} new complaint(s) detected`, 4000);

    const b = base();
    reportSnapshotToAndroid(b, true);
    render();
  }

  /* =====================================================================
     11. OUTPUTS (Summary, Clipboard TSV, CSV Download via Android Storage)
     ===================================================================== */
  function summary() {
    const v = applyFilters(base());
    const c = k => v.filter(kpiFn(k)).length;
    const top = (arr, n) => arr.slice(0, n)
      .map(a => `  • ${a.k}: ${a.t}${a.p ? ` (${a.p} passed)` : ''}`)
      .join('\n');

    const act = v.slice().sort((a, b) => b.score - a.score).slice(0, 10)
      .map(r => `  ${r.id} | ${r.city || r.state} | ${isBlank(r.eng) ? 'No ER' : r.eng} | ${r.ageDays}d | ${r.planFmt || 'No plan'}`)
      .join('\n');

    return `*Complaints Dashboard — ${pref.zone.length ? pref.zone.join(', ') : 'All'} Zone${pref.state.length ? ' / ' + pref.state.join(', ') : ''}${pref.dept.length ? ' / ' + pref.dept.map(pretty).join(', ') : ''}*
${new Date().toLocaleString('en-IN')}

Total: ${c('all')} | Planned: ${c('planned')} | No Plan: ${c('noplan')}
Age 7+ days: ${c('age7')} | Due Today: ${c('today')} | Passed Plan: ${c('passed')}
No Statiq ER: ${c('noeng')} | No ASP ER: ${c('noasp')} | On Hold: ${c('hold')}

*Statiq Engineer*
${top(group(v, r => r.engBlank ? '(Unassigned)' : r.eng), 10)}

*CPO wise*
${top(group(v, r => r.cpo), 8)}

*Top 10 Action Queue* (ID | City | ER | Age | Plan)
${act}`;
  }

  const sortedView = () => lastView.slice().sort((a, b) => b.score - a.score);

  function utf8ToBase64(str) {
    const bytes = new TextEncoder().encode(str);
    let bin = '';
    const chunk = 0x8000;
    for (let i = 0; i < bytes.length; i += chunk) {
      bin += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
    }
    return btoa(bin);
  }

  function csv() {
    const lines = [VIEW.map(c => c[0]).join(',')].concat(
      sortedView().map(r => VIEW.map(c => '"' + cell(c[1](r)).replace(/"/g, '""') + '"').join(','))
    );
    const filename = `NOC_complaints_${pref.zone.length ? pref.zone.join('-').replace(/[^a-z0-9-]/gi, '') : 'all'}_${kpi}_${new Date().toISOString().slice(0, 10)}.csv`;
    const csvContent = '\uFEFF' + lines.join('\n');

    if (hasBridge() && typeof window.AndroidBridge.saveBase64File === 'function') {
      try {
        window.AndroidBridge.saveBase64File(utf8ToBase64(csvContent), filename, 'text/csv');
        say(`Saving ${filename}…`);
        return;
      } catch (e) {}
    }

    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([csvContent], { type: 'text/csv' }));
    a.download = filename;
    a.click();
  }

  /* =====================================================================
     12. NOC COLUMN LAYOUT (1 Pinned on Mobile, 6 Pinned on Desktop)
     ===================================================================== */
  let origDefs = null, layApi = null, lastLayoutModeKey = '';

  const LAY_ORDER = [
    'complaint_id', 'charger_name', 'cin', 'nq_state', 'nq_city',
    'problem_reported', 'nq_address', 'nq_cust', 'nq_mob', 'nq_oem',
    'nq_cpo', 'nq_spare', 'nq_age', 'nq_tat', 'nq_c1', 'nq_rating',
    'nq_dep', 'nq_rem', 'nq_aspco', 'planned_date', 'nq_aspeng',
    'assigned_engineer', 'nq_hold', 'nq_comment', 'nq_below'
  ];

  const ecache = new WeakMap();
  const E = d => {
    let v = ecache.get(d);
    if (!v) {
      v = enrich(norm(d));
      ecache.set(d, v);
    }
    return v;
  };

  function buildDefs(mobile) {
    const O = Object.fromEntries(origDefs.map(c => [c.field || c.colId, c]));
    const cs = { display: 'flex', alignItems: 'center', fontSize: '12px', color: C.navy };

    const T = (id, h, fn, w = 130) => ({
      colId: 'nq_' + id,
      headerName: h,
      width: w,
      cellStyle: cs,
      valueGetter: p => p.data ? fn(p.data) : '',
      tooltipValueGetter: p => p.value
    });

    const txt = k => d => cell(rt(d[k]));
    const X = (k, h) => O[k] ? { ...O[k], headerName: h } : T(k, h, txt(k));
    const P = (d, w) => mobile ? { ...d, pinned: null, lockPinned: false, width: w || d.width } : { ...d, pinned: 'left', lockPinned: true, width: w || d.width };
    const P1 = (d, w) => ({ ...d, pinned: 'left', lockPinned: true, width: w || d.width });

    return [
      P1(X('complaint_id', 'Complaint-ID'), mobile ? 98 : 110),
      P(X('charger_name', 'Charger Name'), 160),
      P(X('cin', 'CIN'), 120),
      P(T('state', 'State', txt('state')), 95),
      P(T('city', 'City', txt('city')), 100),
      P(X('problem_reported', 'Reported Problem'), 180),
      T('address', 'Address', txt('address'), 200),
      T('cust', 'Customer Name', txt('customer_name'), 140),
      T('mob', 'Mobile Number', txt('customer_number'), 130),
      T('oem', 'OEM', txt('parent_account_name'), 100),
      T('cpo', 'CPO', d => E(d).cpo, 110),
      T('spare', 'Required Spare', txt('part_replaced'), 120),
      T('age', 'Ageing', d => E(d).ageDays, 90),
      T('tat', 'TAT in Hrs', d => E(d).tatHrs, 100),
      T('c1', 'Column1', () => '', 90),
      T('rating', 'Rating', () => '', 80),
      T('dep', 'Dependency', () => '', 110),
      T('rem', 'Remarks', d => E(d).why, 200),
      T('aspco', 'ASP ER Name2', d => cell(rt(d.asp_engineering_company_name)) || cell(rt(d.assigned_vendor)), 150),
      X('planned_date', 'Planned Date'),
      {
        colId: 'nq_aspeng',
        headerName: 'ASP engineer Name',
        width: 170,
        cellStyle: cs,
        cellRenderer: p => (p.data && p.data.assigned_asp_engineer) || ''
      },
      X('assigned_engineer', 'Statiq Engineer'),
      T('hold', 'On Hold', d => E(d).holdTxt, 130),
      T('comment', 'Latest Comment', d => E(d).comment, 180),
      T('below', 'ER Planned Below Schedule', d => E(d).below, 180)
    ].concat(origDefs.filter(c =>
      !['complaint_id', 'charger_name', 'cin', 'problem_reported', 'planned_date', 'assigned_engineer'].includes(c.field)
    ));
  }

  function applyLayout(force) {
    const api = gridApi();
    if (!api) return;
    const mobile = isMobileMode();
    const modeKey = `${pref.layout ? 1 : 0}|${mobile ? 'm' : 'd'}`;

    if (api !== layApi) {
      layApi = api;
      origDefs = null;
      lastLayoutModeKey = '';
    }

    const cur = api.getGridOption('columnDefs') || [];
    const ours = cur.some(c => c.colId === 'nq_state' || c.colId === 'sq_state');
    if (!origDefs && !ours) origDefs = cur;
    if (!origDefs) return;

    if (!pref.layout) {
      if (ours) api.setGridOption('columnDefs', origDefs);
      lastLayoutModeKey = modeKey;
      return;
    }

    if (ours && !force && lastLayoutModeKey === modeKey) return;

    api.setGridOption('columnDefs', buildDefs(mobile));
    const all = api.getColumns().map(c => c.getColId());
    const PIN = mobile
      ? ['complaint_id']
      : ['complaint_id', 'charger_name', 'cin', 'nq_state', 'nq_city', 'problem_reported'];

    api.applyColumnState({
      state: LAY_ORDER.concat(all.filter(x => !LAY_ORDER.includes(x))).map(colId => ({
        colId,
        pinned: PIN.includes(colId) ? 'left' : null
      })),
      applyOrder: true
    });
    lastLayoutModeKey = modeKey;
  }

  /* =====================================================================
     12b. OPEN ANY COMPLAINT · SPLIT DRAWER · LIVE SYNC
     ===================================================================== */
  const cdPaper = () => [...document.querySelectorAll('.MuiDrawer-paper')]
    .find(p => /Complaint ID/.test((p.firstElementChild && p.textContent.slice(0, 200)) || ''));

  const drawerOpen = () => !!cdPaper();

  function findOpener(v, d = 0) {
    if (!v || typeof v !== 'object' || d > 8) return null;
    if (Array.isArray(v)) {
      for (const x of v) {
        const r = findOpener(x, d + 1);
        if (r) return r;
      }
      return null;
    }
    const p = v.props || {};
    if (typeof p.onClick === 'function' && /handleComplaintDetails/.test(String(p.onClick))) {
      return p.onClick;
    }
    return findOpener(p.children, d + 1);
  }

  const rowById = id => (gridRows() || []).find(r =>
    (rt(r.complaint_id).match(/\d+/) || [])[0] === String(id)
  );

  const cSearch = () => [...document.querySelectorAll('input')]
    .find(i => i.placeholder === 'Search' && !i.closest('#nq-root'));

  const setInput = (el, val) => {
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(el, val);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new KeyboardEvent('keydown', {
      key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true
    }));
  };

  let restoreSearch = null, opening = false, drawerSeen = null;

  async function openComplaint(id) {
    if (opening || scanning) {
      say(scanning ? 'Refresh running — wait a moment' : 'Opening…');
      return;
    }
    opening = true;
    try {
      let row = rowById(id);
      if (!row) {
        const s = cSearch();
        if (!s) { say('Search box not found'); return; }
        if (restoreSearch === null) restoreSearch = s.value;
        say('Opening #' + id + '…', 1400);
        setInput(s, String(id));
        for (let i = 0; i < 60 && !(row = rowById(id)); i++) {
          await sleep(100);
        }
      }
      const fn = row && findOpener(row.complaint_id);
      if (fn) fn();
      else say('Complaint ' + id + ' not found');
    } finally {
      opening = false;
    }
  }

  const STMAP = {
    'open': 'OPEN',
    'in progress': 'IN_PROGRESS',
    'under observation': 'UNDER_OBSERVATION',
    'resolved': 'RESOLVED',
    'deferred': 'DEFERRED'
  };

  function isRemoteResolutionContext(container) {
    if (!container) return false;
    const controls = [...container.querySelectorAll('.MuiSelect-select, select, input[value]')];
    const hasRemoteSelection = controls.some(el => {
      const txt = ((el.value !== undefined ? el.value : el.textContent) || '').trim();
      return /\bremote(ly)?\b/i.test(txt);
    });
    const hasServiceVisitForm = /add\s*service\s*visit|service\s*visit|visit\s*details|visit\s*closure|site\s*visit/i.test(
      (container.textContent || '').slice(0, 1200)
    );
    return hasRemoteSelection && !hasServiceVisitForm;
  }

  function findBestAttachInput(scopeEl) {
    const excludeModal = el => el && !el.closest('#nq-fsr-modal');
    if (scopeEl) {
      const local = [...scopeEl.querySelectorAll('input[type="file"]')].find(excludeModal);
      if (local) return local;
    }
    const dialogs = [...document.querySelectorAll('.MuiDialog-paper, .MuiDrawer-paper')];
    for (const dlg of dialogs) {
      const inp = [...dlg.querySelectorAll('input[type="file"]')].find(excludeModal);
      if (inp) return inp;
    }
    return [...document.querySelectorAll('input[type="file"]')].find(excludeModal) || null;
  }

  function findChecklistAnchorAfter(scopeEl) {
    const isSelfOrFsr = el => !el || el.closest('#nq-fsr-modal') || el.closest('.nq-sv-fsr-bar');

    // Find the best block wrapping an upload / checklist-image section without climbing to the whole dialog/form
    const liftFieldBlock = startEl => {
      if (!startEl) return null;
      let cur = startEl;
      let best = startEl;
      for (let d = 0; d < 7 && cur && cur.parentElement && cur.parentElement !== scopeEl; d++) {
        const p = cur.parentElement;
        if (!p || p.id === 'nq-fsr-modal') break;
        const pText = (p.textContent || '').trim();
        const inputsCount = p.querySelectorAll('input:not([type="file"]), textarea, select').length;
        const filesCount = p.querySelectorAll('input[type="file"]').length;
        if (p.tagName === 'FORM' || p === document.body || inputsCount >= 3 || filesCount > 1) break;
        if (p.classList.contains('MuiDialogContent-root')) break;
        if (pText.length > 900) break;
        best = p;
        cur = p;
      }
      return best;
    };

    // 1. Prefer explicit Checklist Images / Checklist Photo / Checklist upload container
    const allNodes = [...scopeEl.querySelectorAll('*')].filter(el => !isSelfOrFsr(el));
    const checklistLabelEl = allNodes.reverse().find(el => {
      const ownTxt = [...el.childNodes]
        .filter(n => n.nodeType === 3)
        .map(n => n.textContent || '')
        .join(' ')
        .trim();
      const txt = ownTxt || (el.children.length === 0 ? (el.textContent || '').trim() : '');
      return /checklist\s*(image|images|photo|photos|pic|pics|attachment|upload)?/i.test(txt) && txt.length < 90;
    });

    if (checklistLabelEl) {
      let block = checklistLabelEl;
      for (let d = 0; d < 6 && block && block.parentElement && block.parentElement !== scopeEl; d++) {
        const hasUploadOrPreview = block.querySelector('input[type="file"], img, [class*="upload" i], [class*="drop" i], button');
        if (hasUploadOrPreview) break;
        if (block.parentElement.tagName === 'FORM') break;
        block = block.parentElement;
      }
      const lifted = liftFieldBlock(block);
      if (lifted && lifted.parentElement) return { mode: 'after', el: lifted };
    }

    // 2. Otherwise find the last image/file upload block inside the Add Site Visit form
    const fileInputs = [...scopeEl.querySelectorAll('input[type="file"]')].filter(i => !isSelfOrFsr(i));
    if (fileInputs.length > 0) {
      const lastInp = fileInputs[fileInputs.length - 1];
      const uploadBox = lastInp.closest('[class*="upload" i], [class*="drop" i], .MuiFormControl-root, label') || lastInp.parentElement;
      const lifted = liftFieldBlock(uploadBox || lastInp);
      if (lifted && lifted.parentElement) return { mode: 'after', el: lifted };
    }

    // 3. Fallback: place right above the Submit/Save action bar at bottom of Add Site Visit
    const actionsBar = scopeEl.querySelector('.MuiDialogActions-root');
    if (actionsBar && actionsBar.parentElement) return { mode: 'before', el: actionsBar };

    const submitBtn = [...scopeEl.querySelectorAll('button[type="submit"], button')].reverse().find(b =>
      !isSelfOrFsr(b) && /submit|save|add\s*visit|create|resolve|update/i.test((b.textContent || '').trim())
    );
    if (submitBtn && submitBtn.parentElement && submitBtn.parentElement !== scopeEl) {
      return { mode: 'before', el: submitBtn.parentElement };
    }
    return { mode: 'append', el: scopeEl.querySelector('form') || scopeEl };
  }

  function positionFsrBar(bar, anchor) {
    if (!bar || !anchor || !anchor.el) return;
    if (anchor.mode === 'after' && anchor.el.parentElement) {
      if (anchor.el.nextElementSibling !== bar) {
        anchor.el.insertAdjacentElement('afterend', bar);
      }
    } else if (anchor.mode === 'before' && anchor.el.parentElement) {
      if (anchor.el.previousElementSibling !== bar) {
        anchor.el.parentElement.insertBefore(bar, anchor.el);
      }
    } else if (bar.parentElement !== anchor.el) {
      anchor.el.appendChild(bar);
    }
  }

  function injectServiceVisitFsrBars(tid) {
    const ticketId = tid || (drawerSeen && drawerSeen.id) || '';
    const containers = [...document.querySelectorAll('.MuiDialog-paper, .MuiDrawer-paper')];
    containers.forEach(c => {
      if (c.closest('#nq-fsr-modal') || c.id === 'nq-fsr-sig-modal') return;
      const text = (c.textContent || '').replace(/\s+/g, ' ');
      const fileInp = [...c.querySelectorAll('input[type="file"]')].find(i => !i.closest('#nq-fsr-modal'));
      const hasAddVisitHeader = /add\s*(site|service)\s*visit|checklist\s*(image|images|photo|photos)|site\s*visit\s*(details|closure|form)/i.test(text);
      const hasSvTitle = /add\s*(site|service)\s*visit|service\s*visit|visit\s*done|site\s*visit|field\s*service/i.test(text);
      const isResolveContext = /\bresolv(e|ed|ing)\b/i.test(text);
      const hasEditableFields = !!c.querySelector('form input:not([type="file"]), form textarea, [role="dialog"] input[type="file"]');
      const wantsSiteVisitFsr = !isRemoteResolutionContext(c) && (
        (hasAddVisitHeader && (fileInp || hasEditableFields)) ||
        (hasSvTitle && fileInp) ||
        (!!fileInp && /fsr|service\s*report|visit\s*report|closure\s*report/i.test(text)) ||
        (hasSvTitle && isResolveContext && hasEditableFields)
      );

      if (!wantsSiteVisitFsr) {
        const staleBar = c.querySelector('.nq-sv-fsr-bar');
        if (staleBar) staleBar.remove();
        return;
      }

      // Narrow down to Add Site Visit form / dialog body if inside a broader drawer
      let visitScope = c;
      const formInside = [...c.querySelectorAll('form')].find(f =>
        !f.closest('#nq-fsr-modal') &&
        (/site\s*visit|service\s*visit|checklist/i.test(f.textContent || '') || f.querySelector('input[type="file"]'))
      );
      if (formInside) visitScope = formInside;

      const anchor = findChecklistAnchorAfter(visitScope);
      const existing = c.querySelector('.nq-sv-fsr-bar');
      const saved = ticketId && lastFsrByTicket.get(ticketId);
      if (existing) {
        positionFsrBar(existing, anchor);
        const reBtn = existing.querySelector('[data-nq-reattach-fsr]');
        if (reBtn) {
          reBtn.style.display = saved ? 'inline-flex' : 'none';
          if (saved) reBtn.textContent = 'Attach ' + saved.fileName.slice(0, 18);
        }
        const pushBtn = existing.querySelector('[data-nq-push-fsr-comment]');
        if (pushBtn) {
          pushBtn.style.display = saved ? 'inline-flex' : 'none';
        }
        return;
      }

      const bar = document.createElement('div');
      bar.className = 'nq-sv-fsr-bar';
      bar.innerHTML = `
        <div class="nq-sv-info">
          <div class="nq-sv-title">Site Visit FSR — Field Service Report</div>
          <div class="nq-sv-sub">After adding checklist images, create editable A4 FSR PDF, attach here &amp; push to Cristi comment.</div>
        </div>
        <div class="nq-sv-btns">
          <button type="button" data-nq-create-fsr="${esc(ticketId)}">Create / Edit FSR</button>
          <button type="button" class="grn" data-nq-reattach-fsr="${esc(ticketId)}" style="display:${saved ? 'inline-flex' : 'none'}">${saved ? 'Attach ' + esc(saved.fileName.slice(0, 18)) : 'Attach FSR'}</button>
          <button type="button" class="sec" data-nq-push-fsr-comment="${esc(ticketId)}" style="display:${saved ? 'inline-flex' : 'none'}">Push to Comment</button>
        </div>`;

      bar.querySelector('[data-nq-create-fsr]').onclick = () => {
        pendingAttachTargetInput = findBestAttachInput(visitScope) || findBestAttachInput(c);
        openFsrModal(ticketId || (drawerSeen && drawerSeen.id) || '', visitScope);
      };
      bar.querySelector('[data-nq-reattach-fsr]').onclick = () => {
        const rec = lastFsrByTicket.get(ticketId || (drawerSeen && drawerSeen.id) || '');
        const target = findBestAttachInput(visitScope) || findBestAttachInput(c);
        if (rec && target) {
          attachFileToInput(target, rec.file);
          say('Attached ' + rec.fileName);
        } else {
          say(rec ? 'Open file upload field first to attach' : 'Generate FSR first');
        }
      };
      bar.querySelector('[data-nq-push-fsr-comment]').onclick = () => {
        const rec = lastFsrByTicket.get(ticketId || (drawerSeen && drawerSeen.id) || '');
        if (rec) {
          pushFsrToCristiComment(rec.summary || `Field Service Report attached: ${rec.fileName}`, rec.file, true);
        } else {
          say('Generate FSR first');
        }
      };

      positionFsrBar(bar, anchor);
    });
  }

  function watchDrawer() {
    const p = cdPaper();
    if (p) {
      p.classList.add('nq-cd');
      const box = p.firstElementChild;
      if (box && box.children.length >= 4) box.classList.add('nq-split');
      const idEl = [...p.querySelectorAll('span')].find(s => /^\d{3,}$/.test(s.textContent.trim()));
      const stEl = p.querySelector('.MuiSelect-select');
      const pdEl = [...p.querySelectorAll('input[type=date]')].find(i => i.value);
      if (idEl) {
        const tid = idEl.textContent.trim();
        drawerSeen = {
          id: tid,
          status: stEl ? STMAP[stEl.textContent.trim().toLowerCase()] : null,
          plan: pdEl ? pdEl.value : null
        };
        const hdr = box && box.firstElementChild;
        if (hdr) {
          if (hasBridge() && typeof window.AndroidBridge.openInCsms === 'function' && !p.querySelector('#nq-drawer-csms-btn')) {
            const btn = document.createElement('button');
            btn.id = 'nq-drawer-csms-btn';
            btn.type = 'button';
            btn.textContent = 'Check CSMS Logs';
            btn.style.cssText = 'margin:4px 6px;padding:6px 11px;border-radius:8px;border:1px solid #BFDBFE;background:#EFF6FF;color:#1D4ED8;font-size:12px;font-weight:700;cursor:pointer;flex:none';
            btn.onclick = () => {
              const rec = mergeTicketRec(tid, p);
              const qStr = rec ? (cell(rec.cin) || cell(rec.charger)) : '';
              window.AndroidBridge.openInCsms(qStr, tid);
            };
            hdr.appendChild(btn);
          }
          // Site Visit FSR is placed inside Add Site Visit (after checklist images), not in complaint header
          const oldHdrFsrBtn = p.querySelector('#nq-drawer-fsr-btn');
          if (oldHdrFsrBtn) oldHdrFsrBtn.remove();

          let pushHdrBtn = p.querySelector('#nq-drawer-fsr-comment-btn');
          const hasSavedFsr = !!lastFsrByTicket.get(tid);
          if (!pushHdrBtn) {
            pushHdrBtn = document.createElement('button');
            pushHdrBtn.id = 'nq-drawer-fsr-comment-btn';
            pushHdrBtn.type = 'button';
            pushHdrBtn.textContent = 'Push FSR Comment';
            pushHdrBtn.style.cssText = 'margin:4px 6px;padding:6px 11px;border-radius:8px;border:1px solid #16A34A;background:#16A34A;color:#fff;font-size:12px;font-weight:700;cursor:pointer;flex:none;display:none';
            pushHdrBtn.onclick = () => {
              const saved = lastFsrByTicket.get(tid);
              if (saved) pushFsrToCristiComment(saved.summary || `Field Service Report: ${saved.fileName}`, saved.file, true);
            };
            hdr.appendChild(pushHdrBtn);
          }
          pushHdrBtn.style.display = hasSavedFsr ? 'inline-block' : 'none';
        }
        injectServiceVisitFsrBars(tid);
      }
      return;
    }
    injectServiceVisitFsrBars('');
    if (drawerSeen) {
      const d = drawerSeen;
      drawerSeen = null;
      const r = store.get(d.id);
      if (r) {
        if (d.status) r.status = d.status;
        if (d.plan) r.plan = d.plan;
        invalidateDataCache();
        saveCache();
      }
      if (restoreSearch !== null) {
        const s = cSearch();
        const v = restoreSearch;
        restoreSearch = null;
        if (s && s.value !== v) setInput(s, v);
      }
      render();
    }
  }

  const saveCache = () => {
    try {
      localStorage.setItem(CACHE, JSON.stringify({
        at: scannedAt,
        rows: [...store.values()],
        newIds: [...newIds]
      }));
    } catch (e) {}
  };

  function syncVisible() {
    if (mode !== 'scan' || !store.size || scanning) return false;
    let changed = false;
    (gridRows() || []).forEach(raw => {
      const n = norm(raw);
      if (!n.id) return;
      const o = store.get(n.id);
      if (!o) {
        if (OPEN_ST.includes(n.status)) {
          store.set(n.id, n);
          newIds.add(n.id);
          changed = true;
        }
        return;
      }
      if (o.status !== n.status || o.plan !== n.plan ||
          o.eng !== n.eng || o.asp !== n.asp || o.onHold !== n.onHold) {
        store.set(n.id, n);
        changed = true;
      }
    });
    if (changed) {
      invalidateDataCache();
      saveCache();
    }
    return changed;
  }

  /* =====================================================================
     13. EVENTS (Zero Sticky Filter Popups + Debounced Search)
     ===================================================================== */
  // Close any open multi-select filter menu immediately when tapping outside
  document.addEventListener('click', e => {
    if (!e.target.closest('.nq-ms')) {
      if (openMultiKey) openMultiKey = '';
      root.querySelectorAll('.nq-ms[open]').forEach(d => d.removeAttribute('open'));
    }
  }, true);

  // Lazy-populate <details class="nq-ms"> right when opened so closed filters never clutter DOM
  root.addEventListener('toggle', e => {
    const det = e.target;
    if (!det || !det.matches || !det.matches('.nq-ms')) return;
    const key = det.dataset.ms;
    if (det.open) {
      openMultiKey = key;
      root.querySelectorAll('.nq-ms[open]').forEach(other => {
        if (other !== det) other.removeAttribute('open');
      });
      const menu = det.querySelector('.nq-ms-menu');
      if (menu && !menu.firstElementChild) {
        menu.innerHTML = renderMsMenuContent(key);
      }
    } else if (openMultiKey === key) {
      openMultiKey = '';
    }
  }, true);

  root.addEventListener('click', e => {
    const t = e.target, $ = s => t.closest(s);
    let el;

    if (t.id === 'nq-live-toggle') {
      liveBarExpanded = !liveBarExpanded;
      applyView();
      return;
    }
    if ((el = $('[data-live-filter]'))) {
      openLiveFilter(el.dataset.liveFilter);
      return;
    }
    if ((el = $('[data-view]'))) {
      setView(el.dataset.view);
      return;
    }
    if ((el = $('[data-mtab]'))) {
      mobileTab = el.dataset.mtab;
      openMultiKey = '';
      render();
      return;
    }
    if ((el = $('[data-go]'))) {
      kpi = el.dataset.go;
      filters = {};
      mobileTab = 'queue';
      openMultiKey = '';
      setView('noc');
      return;
    }
    if ((el = $('[data-k]'))) {
      kpi = kpi === el.dataset.k ? 'all' : el.dataset.k;
      openMultiKey = '';
      render();
      return;
    }
    if ((el = $('[data-f]'))) {
      const f = el.dataset.f, v = el.dataset.v;
      filters[f] = toggleSelected(selected(filters[f]), v);
      if (!filters[f].length) delete filters[f];
      if (isMobileMode()) mobileTab = 'queue';
      openMultiKey = '';
      render();
      return;
    }
    if ((el = $('[data-x]'))) {
      delete filters[el.dataset.x];
      openMultiKey = '';
      render();
      return;
    }
    if ((el = $('[data-pref-clear]'))) {
      pref[el.dataset.prefClear.replace('pref-', '')] = [];
      invalidateDataCache();
      savePref();
      openMultiKey = '';
      render();
      return;
    }
    if ($('[data-xk]')) {
      kpi = 'all';
      openMultiKey = '';
      render();
      return;
    }
    if ($('[data-clear]')) {
      filters = {};
      kpi = 'all';
      openMultiKey = '';
      render();
      return;
    }
    if ((el = $('[data-sort]'))) {
      const k = el.dataset.sort;
      sortDir = sortKey === k ? -sortDir : (k === '0' ? 1 : -1);
      sortKey = k;
      render();
      return;
    }
    if ((el = $('[data-cp]'))) {
      navigator.clipboard && navigator.clipboard.writeText(el.dataset.cp)
        .then(() => say('Copied #' + el.dataset.cp))
        .catch(() => say('Copied #' + el.dataset.cp));
      return;
    }
    if ((el = $('[data-csms-q]'))) {
      const cq = el.dataset.csmsQ || '';
      const cid = el.dataset.csmsId || '';
      if (hasBridge() && typeof window.AndroidBridge.openInCsms === 'function') {
        window.AndroidBridge.openInCsms(cq, cid);
      } else {
        say('Opening CSMS…');
      }
      return;
    }
    if ((el = $('[data-id]'))) {
      openComplaint(el.dataset.id);
      return;
    }
    if ((el = $('[data-mx-d]'))) {
      const e2 = el.dataset.mxE, d2 = el.dataset.mxD;
      if (e2) filters.eng = [e2];
      else delete filters.eng;
      filters.pday = [d2];
      kpi = 'all';
      showList = true;
      if (isMobileMode()) mobileTab = 'queue';
      openMultiKey = '';
      render();
      setTimeout(() => {
        const l = root.querySelector('#nq-full') || root.querySelector('#nq-panels');
        l && l.scrollIntoView({ block: 'start', behavior: 'smooth' });
      }, 50);
      return;
    }
    if ((el = $('[data-st]'))) {
      const s = el.dataset.st;
      pref.st = pref.st.includes(s)
        ? pref.st.filter(x => x !== s)
        : pref.st.concat(s);
      invalidateDataCache();
      savePref();
      render();
      return;
    }

    const btnEl = t.closest('button');
    switch (btnEl && btnEl.id) {
      case 'nq-scan':
        scan();
        break;
      case 'nq-filter-toggle':
        mobileFiltersOpen = !mobileFiltersOpen;
        if (!mobileFiltersOpen) openMultiKey = '';
        render();
        break;
      case 'nq-more-toggle':
        mobileMoreOpen = !mobileMoreOpen;
        render();
        break;
      case 'nq-card-mode':
        mobileCardMode = !mobileCardMode;
        render();
        break;
      case 'nq-csv':
        csv();
        break;
      case 'nq-xl':
        navigator.clipboard.writeText(tsv(sortedView()))
          .then(() => say(`${lastView.length} rows copied`));
        break;
      case 'nq-copy':
        navigator.clipboard.writeText(summary())
          .then(() => say('Summary copied — ready for WhatsApp'));
        break;
      case 'nq-list':
        showList = !showList;
        render();
        break;
      case 'nq-lay':
        pref.layout = !pref.layout;
        savePref();
        applyLayout(true);
        render();
        say(pref.layout ? 'NOC column format ON' : 'Original columns restored');
        break;
    }
  });

  root.addEventListener('change', e => {
    const id = e.target.id, val = e.target.value;

    if (e.target.matches('[data-ms-opt]')) {
      const key = e.target.dataset.msOpt, value = e.target.value;
      openMultiKey = key;
      if (key.startsWith('pref-')) {
        const pk = key.slice(5);
        pref[pk] = toggleSelected(selected(pref[pk]), value);
        if (pk === 'zone') {
          pref.state = pref.state.filter(st =>
            rawAll().some(r => r.state === st && pref.zone.includes(r.zone))
          );
        }
        invalidateDataCache();
        savePref();
      } else {
        filters[key] = toggleSelected(selected(filters[key]), value);
        if (!filters[key].length) delete filters[key];
      }
      render();
      return;
    }

    if (id === 'nq-auto') {
      pref.auto = +val;
      setAuto();
    } else if (id === 'nq-topn') {
      pref.topN = +val;
    } else {
      return;
    }
    savePref();
    render();
  });

  root.addEventListener('click', e => {
    const b = e.target.closest('[data-ms-all],[data-ms-none]');
    if (!b) return;
    e.preventDefault();
    e.stopPropagation();
    const key = b.dataset.msAll || b.dataset.msNone;
    const meta = msOptionStore[key];
    const opts = meta ? meta.values : [];
    openMultiKey = key;
    const values = b.hasAttribute('data-ms-all') ? opts : [];
    if (key.startsWith('pref-')) {
      const pk = key.slice(5);
      pref[pk] = values;
      invalidateDataCache();
      savePref();
    } else {
      if (values.length) filters[key] = values;
      else delete filters[key];
    }
    render();
  });

  let searchTimer = null;
  root.addEventListener('input', e => {
    if (e.target.id === 'nq-q') {
      const nextQ = e.target.value.trim().toLowerCase();
      clearTimeout(searchTimer);
      searchTimer = setTimeout(() => {
        q = nextQ;
        render();
      }, 120);
      return;
    }
    if (e.target.matches('[data-ms-search]')) {
      const term = e.target.value.toLowerCase();
      const menu = e.target.closest('.nq-ms-menu');
      menu.querySelectorAll('.nq-ms-opt').forEach(o => {
        o.style.display = o.textContent.toLowerCase().includes(term) ? 'flex' : 'none';
      });
    }
  });

  /* =====================================================================
     14b. FIELD SERVICE REPORT (FSR) BUILDER FOR SITE VISIT CLOSURE
     ===================================================================== */
  const STATIQ_LOGO_URL = 'https://is4-ssl.mzstatic.com/image/thumb/Purple116/v4/60/6d/a4/606da440-a77b-06b3-8ae7-a2de8bd5a07c/AppIcon-0-0-1x_U007emarketing-0-0-0-7-0-0-sRGB-0-0-0-GLES2_U002c0-512MB-85-220-0-0.png/1200x630wa.png';
  const STATIQ_SVG_FALLBACK = `<svg width="68" height="68" viewBox="0 0 68 68" xmlns="http://www.w3.org/2000/svg"><rect width="68" height="68" rx="14" fill="#004AAD"/><path d="M38 14L22 37h12l-4 17 16-23H34l4-17z" fill="#FC5735"/><text x="34" y="61" text-anchor="middle" fill="#fff" font-size="9" font-weight="800" font-family="Arial">STATIQ</text></svg>`;
  const lastFsrByTicket = new Map();
  const fsrCallbacks = new Map();
  let pendingAttachTargetInput = null;

  function toLocalInputIso(dateObj) {
    const pad = n => String(n).padStart(2, '0');
    return `${dateObj.getFullYear()}-${pad(dateObj.getMonth() + 1)}-${pad(dateObj.getDate())}T${pad(dateObj.getHours())}:${pad(dateObj.getMinutes())}`;
  }

  function guessChargerType(rec) {
    const src = ((rec && (rec.chargerType + ' ' + rec.charger)) || '').toLowerCase();
    if (/dcv4/.test(src)) return 'DCV4';
    if (/dcv2/.test(src)) return 'DCV2';
    if (/dcv1/.test(src)) return 'DCV1';
    if (/11\s*kw|nectar\s*11/.test(src)) return 'Nectar 11KW';
    if (/7\.4\s*kw|nectar\s*7/.test(src)) return 'Nectar 7.4KW';
    if (/22\s*kw|wall\s*box/.test(src)) return '22KW AC wallBox';
    if (/3\s*in\s*one|3inone/.test(src)) return '3inOne';
    if (/adwall/.test(src)) return 'Adwall';
    if (/pillar/.test(src)) return 'Pillar';
    if (/\bdc\b|ccs2|fast/.test(src)) return 'DC Fast Charger';
    return '';
  }

  function attachFileToInput(inputEl, file) {
    if (!inputEl || !file) return false;
    try {
      const dt = new DataTransfer();
      if (inputEl.multiple && inputEl.files && inputEl.files.length) {
        Array.from(inputEl.files).forEach(existing => {
          if (existing.name !== file.name) dt.items.add(existing);
        });
      }
      dt.items.add(file);
      inputEl.files = dt.files;
      inputEl.dispatchEvent(new Event('input', { bubbles: true }));
      inputEl.dispatchEvent(new Event('change', { bubbles: true }));
      return true;
    } catch (e) {
      return false;
    }
  }

  function base64ToPdfFile(base64, fileName) {
    const bin = atob(base64);
    const len = bin.length;
    const bytes = new Uint8Array(len);
    for (let i = 0; i < len; i++) bytes[i] = bin.charCodeAt(i);
    return new File([bytes], fileName, { type: 'application/pdf', lastModified: Date.now() });
  }

  function scrapeDrawerTicketFields(drawerEl, fallbackTid) {
    const out = {};
    const scope = (drawerEl && drawerEl.closest && drawerEl.closest('.MuiDrawer-paper')) || cdPaper() || drawerEl;
    if (!scope) return out;

    if (fallbackTid) out.id = String(fallbackTid).trim();
    if (!out.id) {
      const idEl = [...scope.querySelectorAll('span,div,h1,h2,h3,h4')].find(s => /^\d{3,}$/.test((s.textContent || '').trim()));
      if (idEl) out.id = idEl.textContent.trim();
    }

    const assignByLabel = (rawLabel, rawVal) => {
      const lbl = String(rawLabel || '').replace(/[:*\s]+/g, ' ').trim().toLowerCase();
      const val = String(rawVal || '').replace(/\s+/g, ' ').trim();
      if (!lbl || !val || val === '-' || val === '--' || val.toLowerCase() === 'n/a') return;
      if (/^(customer\s*name|caller\s*name|user\s*name|complainant)$/.test(lbl) && !out.custName) out.custName = val;
      else if (/^(contact\s*(no|number|phone)|customer\s*(no|number|phone|mobile)|mobile(\s*number)?|phone)$/.test(lbl) && !out.custNo) out.custNo = val;
      else if (/^(station(\s*name)?|site\s*name|hub)$/.test(lbl) && !out.station) out.station = val;
      else if (/^(site\s*address|address|location)$/.test(lbl) && !out.address) out.address = val;
      else if (/^(charger(\s*name)?|evse(\s*name)?)$/.test(lbl) && !out.charger) out.charger = val;
      else if (/^(charger\s*type|evse\s*type|connector\s*type)$/.test(lbl) && !out.chargerType) out.chargerType = val;
      else if (/^(cin|serial(\s*no|\s*number)?|charger\s*serial)$/.test(lbl) && !out.cin) out.cin = val;
      else if (/^(assigned\s*engineer|statiq\s*engineer|engineer(\s*name)?)$/.test(lbl) && !out.eng) out.eng = val;
      else if (/^(asp\s*engineer(\s*name)?|assigned\s*asp(\s*engineer)?)$/.test(lbl) && !out.asp) out.asp = val;
      else if (/^(reported\s*problem|problem(\s*reported)?|issue(\s*reported)?|complaint\s*description|description)$/.test(lbl) && !out.problem) out.problem = val;
      else if (/^(cpo|account(\s*name)?|parent\s*account)$/.test(lbl) && !out.cpo) out.cpo = val;
      else if (/^city$/.test(lbl) && !out.city) out.city = val;
      else if (/^state$/.test(lbl) && !out.state) out.state = val;
    };

    const detailsScope = scope.querySelector('.nq-split > div:nth-child(3)') || scope;
    // Scan paired label -> value blocks in Cristalina drawer
    detailsScope.querySelectorAll('div, p, li, tr').forEach(node => {
      if (node.closest('#nq-fsr-modal') || node.closest('.nq-sv-fsr-bar')) return;
      if (node.children.length === 2) {
        const a = (node.children[0].textContent || '').trim();
        const b = (node.children[1].textContent || '').trim();
        if (a && b && a.length < 40 && b.length < 220 && a !== b) assignByLabel(a, b);
      } else if (node.children.length === 0) {
        const txt = (node.textContent || '').trim();
        const m = txt.match(/^([A-Za-z0-9 /\-]{2,36})\s*:\s*(.{1,200})$/);
        if (m) assignByLabel(m[1], m[2]);
      }
    });

    detailsScope.querySelectorAll('input, textarea, select').forEach(inp => {
      if (inp.closest('#nq-fsr-modal')) return;
      const v = inp.value && String(inp.value).trim();
      if (!v) return;
      const lblNode = inp.closest('.MuiFormControl-root')?.querySelector('label');
      const lbl = (lblNode && lblNode.textContent) || inp.getAttribute('aria-label') || inp.getAttribute('placeholder') || inp.name || '';
      assignByLabel(lbl, v);
    });

    return out;
  }

  function mergeTicketRec(tid, sourceContainer) {
    const key = String(tid || (drawerSeen && drawerSeen.id) || '').trim();
    const cached = (key && store.get(key)) || null;
    const gridRow = key && rowById(key) ? norm(rowById(key)) : null;
    const scraped = scrapeDrawerTicketFields(sourceContainer, key);
    const merged = { ...(gridRow || {}), ...(cached || {}) };
    Object.keys(scraped).forEach(k => {
      if (isBlank(merged[k]) && !isBlank(scraped[k])) merged[k] = scraped[k];
    });
    if (key && isBlank(merged.id)) merged.id = key;
    return merged;
  }

  function setReactInputText(el, text) {
    if (!el) return false;
    const str = String(text || '');
    el.focus();
    if (el.isContentEditable) {
      el.textContent = str;
      el.dispatchEvent(new InputEvent('input', { bubbles: true, data: str, inputType: 'insertText' }));
      return true;
    }
    const proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
    const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;
    const tracker = el._valueTracker;
    if (tracker) tracker.setValue('');
    if (setter) setter.call(el, str);
    else el.value = str;
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
    return true;
  }

  function findCristiCommentTarget() {
    const drawer = cdPaper();
    if (!drawer) return null;
    const scopes = [
      drawer.querySelector('.nq-split > div:nth-child(4)'),
      ...[...drawer.querySelectorAll('div, section, form')].filter(el =>
        !el.closest('#nq-fsr-modal') &&
        !el.closest('.nq-sv-fsr-bar') &&
        /comment|activity|remark|note/i.test((el.textContent || '').slice(0, 120)) &&
        el.querySelector('textarea, input[type="text"], [contenteditable="true"]')
      ),
      drawer
    ].filter(Boolean);

    const isUsableTextEl = el => {
      if (!el || el.closest('#nq-fsr-modal') || el.closest('.nq-sv-fsr-bar')) return false;
      if (el.disabled || el.readOnly) return false;
      if (el.getAttribute('aria-hidden') === 'true' || el.tabIndex === -1) return false;
      const st = getComputedStyle(el);
      if (st.display === 'none' || st.visibility === 'hidden') return false;
      return el.getBoundingClientRect().height > 8;
    };

    let textEl = null, fileEl = null, sendBtn = null, hostScope = null;
    for (const sc of scopes) {
      const candText = [...sc.querySelectorAll('textarea, input[type="text"], input:not([type]), [contenteditable="true"]')]
        .find(el => {
          if (!isUsableTextEl(el)) return false;
          if (el.tagName === 'TEXTAREA' || el.isContentEditable) return true;
          const hint = ((el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '') + ' ' + (el.name || '')).toLowerCase();
          return /comment|note|message|reply|remark|type|write/.test(hint);
        });
      if (!candText) continue;
      textEl = candText;
      hostScope = candText.closest('form') || candText.parentElement?.parentElement?.parentElement || sc;
      fileEl = [...sc.querySelectorAll('input[type="file"]')].find(i => !i.closest('#nq-fsr-modal'))
        || [...drawer.querySelectorAll('input[type="file"]')].find(i => !i.closest('#nq-fsr-modal') && !i.closest('.MuiDialog-paper'))
        || null;
      const btns = [...hostScope.querySelectorAll('button, [role="button"]')].filter(b =>
        !b.closest('#nq-fsr-modal') && !b.closest('.nq-sv-fsr-bar') && b.getClientRects().length
      );
      sendBtn = btns.find(b => {
        const label = ((b.textContent || '') + ' ' + (b.getAttribute('aria-label') || '') + ' ' + (b.title || '')).trim();
        if (/^(attach|upload|close|cancel|clear|remove|delete|emoji)/i.test(label)) return false;
        if (/\b(send|post|comment|submit|add\s*comment|reply|save)\b/i.test(label)) return true;
        return !!b.querySelector('svg[data-testid*="Send" i], svg[data-testid*="ArrowUp" i], svg[data-testid*="ArrowForward" i]');
      }) || btns.reverse().find(b => !b.querySelector('input[type="file"]') && !/close|cancel|attach/i.test((b.getAttribute('aria-label') || b.title || b.textContent || '')));
      break;
    }
    return textEl ? { drawer, hostScope, textEl, fileEl, sendBtn } : null;
  }

  function pushFsrToCristiComment(summaryText, pdfFile, autoPost) {
    const target = findCristiCommentTarget();
    const svInput = findBestAttachInput(document.querySelector('.MuiDialog-paper') || cdPaper());
    let svAttached = false;
    if (pdfFile && svInput && svInput !== (target && target.fileEl)) {
      svAttached = attachFileToInput(svInput, pdfFile);
    }
    if (!target) {
      if (hasBridge() && typeof window.AndroidBridge.copyToClipboard === 'function') {
        window.AndroidBridge.copyToClipboard(summaryText);
      }
      say(
        svAttached
          ? 'Attached FSR PDF! Open Complaint Comment tab to paste copied summary.'
          : 'Open a Complaint Detail drawer to push FSR into Comments (summary copied).',
        3600
      );
      return false;
    }

    setReactInputText(target.textEl, summaryText);
    let commentFileAttached = false;
    if (pdfFile && target.fileEl) {
      commentFileAttached = attachFileToInput(target.fileEl, pdfFile);
    }
    target.textEl.scrollIntoView({ behavior: 'smooth', block: 'center' });

    if (autoPost && target.sendBtn) {
      setTimeout(() => {
        if (target.sendBtn && target.sendBtn.isConnected && !target.sendBtn.disabled) {
          target.sendBtn.click();
          say(
            commentFileAttached
              ? 'FSR PDF & summary posted to Cristi comment!'
              : (svAttached
                ? 'FSR comment posted! (PDF downloaded & attached to Service Visit)'
                : 'FSR comment posted! PDF saved in Downloads/CristalinaNOC'),
            3500
          );
        } else {
          say(
            commentFileAttached
              ? 'FSR comment & PDF filled — tap Send in Cristi'
              : 'FSR comment filled — attach PDF from Downloads/CristalinaNOC if needed & tap Send',
            3500
          );
        }
      }, 220);
    } else {
      say(
        commentFileAttached
          ? 'FSR comment & PDF uploaded into Cristi comment box — tap Send!'
          : 'FSR summary filled into Cristi comment box!',
        3200
      );
    }
    return true;
  }

  function setupSignatureCanvas(canvas) {
    if (!canvas || canvas.__nqSigReady) return;
    canvas.__nqSigReady = true;
    const ctx = canvas.getContext('2d');
    ctx.lineWidth = 2.4;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.strokeStyle = '#0F172A';
    let drawing = false;
    const coords = (clientX, clientY) => {
      const r = canvas.getBoundingClientRect();
      return {
        x: (clientX - r.left) * (canvas.width / Math.max(1, r.width)),
        y: (clientY - r.top) * (canvas.height / Math.max(1, r.height))
      };
    };
    canvas.addEventListener('pointerdown', e => {
      e.preventDefault();
      drawing = true;
      canvas.setPointerCapture && canvas.setPointerCapture(e.pointerId);
      const pt = coords(e.clientX, e.clientY);
      ctx.beginPath();
      ctx.moveTo(pt.x, pt.y);
    });
    canvas.addEventListener('pointermove', e => {
      if (!drawing) return;
      e.preventDefault();
      const pt = coords(e.clientX, e.clientY);
      ctx.lineTo(pt.x, pt.y);
      ctx.stroke();
    });
    const stop = () => { drawing = false; };
    canvas.addEventListener('pointerup', stop);
    canvas.addEventListener('pointercancel', stop);
  }

  function compressImageToDataUrl(file, maxDim = 1400) {
    return new Promise(resolve => {
      const reader = new FileReader();
      reader.onload = ev => {
        const raw = String(ev.target.result || '');
        const img = new Image();
        img.onload = () => {
          let w = img.width, h = img.height;
          if (w > maxDim || h > maxDim) {
            if (w >= h) { h = Math.round(h * maxDim / w); w = maxDim; }
            else { w = Math.round(w * maxDim / h); h = maxDim; }
          }
          const c = document.createElement('canvas');
          c.width = w;
          c.height = h;
          c.getContext('2d').drawImage(img, 0, 0, w, h);
          resolve(c.toDataURL('image/jpeg', 0.85));
        };
        img.onerror = () => resolve(raw);
        img.src = raw;
      };
      reader.onerror = () => resolve('');
      reader.readAsDataURL(file);
    });
  }

  const fsrDraftsByTicket = new Map();

  function collectFsrData(modalEl) {
    const val = name => {
      const el = modalEl.querySelector(`[name="${name}"]`);
      return el ? String(el.value || '').trim() : '';
    };
    const rowData = (tblId, cols) => [...modalEl.querySelectorAll(`#${tblId} tbody tr`)].map(tr => {
      const ins = [...tr.querySelectorAll('input')].map(i => i.value.trim());
      return ins.some(Boolean) ? ins.slice(0, cols) : null;
    }).filter(Boolean);

    const isCanvasBlank = c => {
      if (!c) return true;
      const ctx = c.getContext('2d');
      const d = ctx.getImageData(0, 0, c.width, c.height).data;
      for (let i = 3; i < d.length; i += 4) if (d[i] > 10) return false;
      return true;
    };
    const custSigCanvas = modalEl.querySelector('#nq-fsr-sig-cust');
    const engSigCanvas = modalEl.querySelector('#nq-fsr-sig-eng');

    return {
      custName: val('custName'),
      contPerson: val('contPerson'),
      contNum: val('contNum'),
      tkt: val('tkt'),
      chargerName: val('chargerName'),
      serialNo: val('serialNo'),
      srvType: val('srvType'),
      sysType: val('sysType'),
      simNum: val('simNum'),
      callType: val('callType'),
      callStatus: val('callStatus'),
      startDate: val('startDate'),
      endDate: val('endDate'),
      addr: val('addr'),
      rn: val('rn'),
      yn: val('yn'),
      bn: val('bn'),
      pen: val('pen'),
      ry: val('ry'),
      yb: val('yb'),
      br: val('br'),
      en: val('en'),
      mLED: val('mLED'),
      fLED: val('fLED'),
      eStop: val('eStop'),
      smr: val('smr'),
      obs: val('obs'),
      action: val('action'),
      recom: val('recom'),
      sigCustName: val('sigCustName'),
      sigCustRemark: val('sigCustRemark'),
      sigEngName: val('sigEngName'),
      sparesUsed: rowData('nq-fsr-spares-used', 5),
      sparesFaulty: rowData('nq-fsr-spares-faulty', 5),
      powerMods: rowData('nq-fsr-power-mods', 3),
      beforeImgs: [...modalEl.querySelectorAll('#nq-fsr-before-gal img')].map(i => i.src).filter(Boolean),
      afterImgs: [...modalEl.querySelectorAll('#nq-fsr-after-gal img')].map(i => i.src).filter(Boolean),
      custSig: !isCanvasBlank(custSigCanvas) ? custSigCanvas.toDataURL('image/png') : '',
      engSig: !isCanvasBlank(engSigCanvas) ? engSigCanvas.toDataURL('image/png') : ''
    };
  }

  function collectFsrHtml(modalEl) {
    const d = collectFsrData(modalEl);
    const fmtDt = v => v ? v.replace('T', ' ') : '-';
    const renderRows = (rows, colCount) => rows.length
      ? rows.map(r => `<tr>${Array.from({ length: colCount }, (_, i) => `<td>${esc(r[i] || '-')}</td>`).join('')}</tr>`).join('')
      : `<tr><td colspan="${colCount}" style="color:#94A3B8;text-align:center">Nil</td></tr>`;

    return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=794, initial-scale=1.0">
<title>Statiq Field Service Report - ${esc(d.tkt || 'Draft')}</title>
<style>
  @page{size:A4 portrait;margin:8mm}
  *{box-sizing:border-box}
  html,body{width:794px;margin:0;padding:0;background:#fff;color:#1E293B;font-family:'Segoe UI',Arial,sans-serif;font-size:12px}
  body{padding:8px}
  @media print{body{padding:0;width:100%}}
  .wrap{width:100%;border:1.5px solid #004AAD;border-radius:8px;overflow:visible}
  .hdr{display:flex;align-items:center;padding:14px 18px;background:#fff;border-bottom:1px solid #E2E8F0;break-inside:avoid;page-break-inside:avoid}
  .logo{width:74px;flex:none;display:flex;align-items:center;justify-content:center}
  .logo img{width:64px;height:64px;border-radius:12px;object-fit:cover}
  .comp{flex:1;padding-left:16px;margin-left:12px;border-left:2px solid #E2E8F0}
  .comp h1{margin:0;font-size:17px;color:#004AAD;text-transform:uppercase}
  .comp p{margin:4px 0 0;font-size:11.5px;color:#64748B;line-height:1.4}
  .tbar{background:#004AAD;color:#fff;text-align:center;padding:8px;font-size:13px;font-weight:700;letter-spacing:2px;text-transform:uppercase;break-inside:avoid;page-break-inside:avoid}
  .sec{padding:11px 16px;border-top:1px solid #F1F5F9}
  .sh{font-size:12px;font-weight:700;color:#004AAD;text-transform:uppercase;margin:0 0 8px;border-bottom:1.5px solid #DBEAFE;padding-bottom:3px;break-after:avoid;page-break-after:avoid}
  .kv{display:grid;grid-template-columns:repeat(3,1fr);gap:8px 10px;break-inside:avoid;page-break-inside:avoid}
  .kv4{display:grid;grid-template-columns:repeat(4,1fr);gap:8px 10px;break-inside:avoid;page-break-inside:avoid}
  .f{border:1px solid #E2E8F0;border-radius:5px;padding:5px 8px;background:#F8FAFC}
  .f b{display:block;font-size:10px;color:#64748B;margin-bottom:2px}
  .f span{font-size:11.5px;font-weight:600;color:#0F172A;word-break:break-word}
  table{width:100%;border-collapse:collapse;font-size:11px;margin-top:4px}
  tr{break-inside:avoid;page-break-inside:avoid}
  th,td{border:1px solid #CBD5E1;padding:5px 7px;text-align:left}
  th{background:#EFF6FF;color:#004AAD}
  .sumbox{border:1px solid #CBD5E1;border-radius:6px;padding:7px 9px;margin-bottom:7px;background:#FAFAFA;break-inside:avoid;page-break-inside:avoid}
  .sumbox b{display:block;font-size:10.5px;color:#004AAD;margin-bottom:3px}
  .sumbox span{white-space:pre-wrap;word-break:break-word;display:block}
  .gal{display:flex;flex-wrap:wrap;gap:8px;margin-top:5px;align-items:flex-start}
  .gal img{width:auto;height:auto;max-width:245px;max-height:320px;object-fit:contain;background:#F8FAFC;border:1px solid #CBD5E1;border-radius:5px;break-inside:avoid;page-break-inside:avoid}
  .sigs{display:flex;gap:16px;margin-top:8px;break-inside:avoid;page-break-inside:avoid}
  .sig{flex:1;border:1px solid #CBD5E1;border-radius:6px;padding:8px;text-align:center;background:#FAFAFA;break-inside:avoid;page-break-inside:avoid}
  .sig img{max-height:78px;max-width:100%;display:block;margin:4px auto}
  .foot{text-align:center;padding:10px;font-size:11px;color:#475569;border-top:1px solid #E2E8F0;background:#F8FAFC;break-inside:avoid;page-break-inside:avoid}
</style>
</head>
<body>
<div class="wrap">
  <div class="hdr">
    <div class="logo">${STATIQ_SVG_FALLBACK}</div>
    <div class="comp">
      <h1>Sharify Services Private Limited</h1>
      <p><strong>Registered Office:</strong> Building No. 9B, 3rd Floor, DLF Cyber City, Gurugram, Haryana, 122022</p>
    </div>
  </div>
  <div class="tbar">Field Service Report</div>

  <div class="sec">
    <div class="kv">
      <div class="f"><b>Customer Name</b><span>${esc(d.custName || '-')}</span></div>
      <div class="f"><b>Site Contact Person</b><span>${esc(d.contPerson || '-')}</span></div>
      <div class="f"><b>Contact Number</b><span>${esc(d.contNum || '-')}</span></div>
      <div class="f"><b>Ticket ID</b><span>${esc(d.tkt || '-')}</span></div>
      <div class="f"><b>Charger Name</b><span>${esc(d.chargerName || '-')}</span></div>
      <div class="f"><b>Serial No.</b><span>${esc(d.serialNo || '-')}</span></div>
      <div class="f"><b>Service Category</b><span>${esc(d.srvType || '-')}</span></div>
      <div class="f"><b>Charger Type</b><span>${esc(d.sysType || '-')}</span></div>
      <div class="f"><b>SIM Card Number</b><span>${esc(d.simNum || '-')}</span></div>
      <div class="f"><b>Nature of Call</b><span>${esc(d.callType || '-')}</span></div>
      <div class="f"><b>Status</b><span>${esc(d.callStatus || '-')}</span></div>
      <div class="f"><b>Service Start / End</b><span>${esc(fmtDt(d.startDate))} → ${esc(fmtDt(d.endDate))}</span></div>
    </div>
    <div class="f" style="margin-top:8px"><b>Site Address</b><span>${esc(d.addr || '-')}</span></div>
  </div>

  <div class="sec">
    <div class="sh">Power Input Parameters &amp; Operational Checklist</div>
    <div class="kv4">
      <div class="f"><b>R to N (V)</b><span>${esc(d.rn || '-')}</span></div>
      <div class="f"><b>Y to N (V)</b><span>${esc(d.yn || '-')}</span></div>
      <div class="f"><b>B to N (V)</b><span>${esc(d.bn || '-')}</span></div>
      <div class="f"><b>PE to N (V)</b><span>${esc(d.pen || '-')}</span></div>
      <div class="f"><b>R to Y (V)</b><span>${esc(d.ry || '-')}</span></div>
      <div class="f"><b>Y to B (V)</b><span>${esc(d.yb || '-')}</span></div>
      <div class="f"><b>B to R (V)</b><span>${esc(d.br || '-')}</span></div>
      <div class="f"><b>Earthing Condition</b><span>${esc(d.en || '-')}</span></div>
      <div class="f"><b>Mains LED</b><span>${esc(d.mLED || '-')}</span></div>
      <div class="f"><b>Fault LED</b><span>${esc(d.fLED || '-')}</span></div>
      <div class="f"><b>Emergency Switch</b><span>${esc(d.eStop || '-')}</span></div>
      <div class="f"><b>SPD Status</b><span>${esc(d.smr || '-')}</span></div>
    </div>
  </div>

  <div class="sec">
    <div class="sh">Spares / Components Consumed</div>
    <table><thead><tr><th>Description</th><th>Serial</th><th>Remark</th><th>Qty</th><th>SKU</th></tr></thead>
    <tbody>${renderRows(d.sparesUsed, 5)}</tbody></table>
    <div class="sh" style="margin-top:10px">Defective Components</div>
    <table><thead><tr><th>Description</th><th>Serial</th><th>Remark</th><th>Qty</th><th>SKU</th></tr></thead>
    <tbody>${renderRows(d.sparesFaulty, 5)}</tbody></table>
    <div class="sh" style="margin-top:10px">Power Module Details</div>
    <table><thead><tr><th>Serial No</th><th>Status</th><th>Remarks</th></tr></thead>
    <tbody>${renderRows(d.powerMods, 3)}</tbody></table>
  </div>

  <div class="sec">
    <div class="sh">Visit Summary</div>
    <div class="sumbox"><b>Detailed Observation</b><span>${esc(d.obs || '-')}</span></div>
    <div class="sumbox"><b>Action Taken</b><span>${esc(d.action || '-')}</span></div>
    <div class="sumbox"><b>Recommendations to Customer</b><span>${esc(d.recom || '-')}</span></div>
  </div>

  ${(d.beforeImgs.length || d.afterImgs.length) ? `<div class="sec">
    <div class="sh">Site Photos</div>
    ${d.beforeImgs.length ? `<div style="margin-bottom:8px"><b style="color:#DC2626">Before Rectification Photos</b><div class="gal">${d.beforeImgs.map(s => `<img src="${s}">`).join('')}</div></div>` : ''}
    ${d.afterImgs.length ? `<div><b style="color:#16A34A">After Rectification Photos</b><div class="gal">${d.afterImgs.map(s => `<img src="${s}">`).join('')}</div></div>` : ''}
  </div>` : ''}

  <div class="sec">
    <div class="sh">Signatories</div>
    <div class="kv">
      <div class="f"><b>Customer Name</b><span>${esc(d.sigCustName || d.custName || '-')}</span></div>
      <div class="f"><b>Customer Remark</b><span>${esc(d.sigCustRemark || '-')}</span></div>
      <div class="f"><b>Engineer Name</b><span>${esc(d.sigEngName || '-')}</span></div>
    </div>
    <div class="sigs">
      <div class="sig"><b>Customer Signature</b>${d.custSig ? `<img src="${d.custSig}">` : '<div style="height:54px;line-height:54px;color:#94A3B8">Not signed</div>'}</div>
      <div class="sig"><b>Engineer Signature</b>${d.engSig ? `<img src="${d.engSig}">` : '<div style="height:54px;line-height:54px;color:#94A3B8">Not signed</div>'}</div>
    </div>
  </div>

  <div class="foot">For any assistance, please contact Statiq Customer Care 24×7: <strong>+91 8070743743</strong></div>
</div>
</body>
</html>`;
  }

  function collectFsrCommentSummary(modalEl, fileName) {
    const val = name => {
      const el = modalEl.querySelector(`[name="${name}"]`);
      return el ? String(el.value || '').trim() : '';
    };
    const rowSummary = tblId => [...modalEl.querySelectorAll(`#${tblId} tbody tr`)].map(tr => {
      const ins = [...tr.querySelectorAll('input')].map(i => i.value.trim()).filter(Boolean);
      return ins.join(' / ');
    }).filter(Boolean);

    const spares = rowSummary('nq-fsr-spares-used');
    const faulty = rowSummary('nq-fsr-spares-faulty');
    const mods = rowSummary('nq-fsr-power-mods');
    const pwr = [
      val('rn') && `R-N:${val('rn')}V`,
      val('yn') && `Y-N:${val('yn')}V`,
      val('bn') && `B-N:${val('bn')}V`,
      val('en') && `Earthing:${val('en')}`
    ].filter(Boolean).join(', ');
    const chk = [
      val('mLED') && `Mains LED:${val('mLED')}`,
      val('fLED') && `Fault LED:${val('fLED')}`,
      val('eStop') && `E-Stop:${val('eStop')}`,
      val('smr') && `SPD:${val('smr')}`
    ].filter(Boolean).join(', ');

    const lines = [
      `[Field Service Report${val('tkt') ? ' #' + val('tkt') : ''}]`,
      `Status: ${val('callStatus') || 'Completed'} | Call: ${val('callType') || 'Breakdown Repair'}${val('srvType') ? ' | ' + val('srvType') : ''}`,
      `Charger: ${val('chargerName') || '-'}${val('serialNo') ? ' (S/N: ' + val('serialNo') + ')' : ''}${val('sysType') ? ' [' + val('sysType') + ']' : ''}`,
      val('obs') ? `Observation: ${val('obs')}` : '',
      val('action') ? `Action Taken: ${val('action')}` : '',
      spares.length ? `Spares Consumed: ${spares.join('; ')}` : '',
      faulty.length ? `Defective Parts: ${faulty.join('; ')}` : '',
      mods.length ? `Power Modules: ${mods.join('; ')}` : '',
      pwr ? `Power Input: ${pwr}` : '',
      chk ? `Checklist: ${chk}` : '',
      val('recom') ? `Recommendation: ${val('recom')}` : '',
      `Engineer: ${val('sigEngName') || '-'} | Customer: ${val('sigCustName') || val('custName') || '-'}`,
      fileName ? `FSR PDF: ${fileName}` : ''
    ].filter(Boolean);
    return lines.join('\n');
  }

  function applyCristiPrefill(modalEl, ticketId, sourceContainer, forceOverwrite) {
    const rec = mergeTicketRec(ticketId, sourceContainer);
    const addrFull = [cell(rec.address), cell(rec.station), cell(rec.city), cell(rec.state)].filter(Boolean).join(', ');
    const guessedSys = guessChargerType(rec);
    const setField = (name, value) => {
      if (!value) return;
      const el = modalEl.querySelector(`[name="${name}"]`);
      if (!el) return;
      if (forceOverwrite || !String(el.value || '').trim()) {
        el.value = value;
      }
    };
    setField('custName', cell(rec.custName) || cell(rec.cpo));
    setField('contPerson', cell(rec.custName));
    setField('chargerName', cell(rec.charger));
    setField('contNum', cell(rec.custNo));
    setField('addr', addrFull);
    setField('tkt', cell(rec.id) || ticketId);
    setField('serialNo', cell(rec.cin));
    setField('sysType', guessedSys);
    setField('obs', cell(rec.problem));
    setField('sigCustName', cell(rec.custName));
    setField('sigEngName', cell(rec.eng) || cell(rec.asp));
    return rec;
  }

  function openFsrModal(ticketId, sourceContainer) {
    const old = document.getElementById('nq-fsr-modal');
    if (old) old.remove();

    const tid = String(ticketId || (drawerSeen && drawerSeen.id) || '').trim();
    const rec = mergeTicketRec(tid, sourceContainer);
    const now = new Date();
    const start = new Date(now.getTime() - 3600000);
    const addrFull = [cell(rec.address), cell(rec.station), cell(rec.city), cell(rec.state)].filter(Boolean).join(', ');
    const guessedSys = guessChargerType(rec);
    const chargerOpts = ['', 'DCV4', 'DCV2', 'Nectar 11KW', 'Nectar 7.4KW', '22KW AC wallBox', '3inOne', 'DCV1', 'Adwall', 'Pillar', 'DC Fast Charger'];

    const modal = document.createElement('div');
    modal.id = 'nq-fsr-modal';
    modal.innerHTML = `
      <div class="nq-fsr-shell">
        <div class="nq-fsr-topbar">
          <h3>Field Service Report ${rec.id || tid ? '· #' + esc(rec.id || tid) : ''}</h3>
          <button type="button" id="nq-fsr-refill-btn" title="Re-fill fields from Cristi ticket">Re-fill Cristi</button>
          <button type="button" id="nq-fsr-close">Close ✕</button>
        </div>
        <div class="nq-fsr-body">
          <div class="nq-fsr-card">
            <div class="nq-fsr-hdr">
              <div style="position:relative;width:68px;height:68px;flex:none">
                ${STATIQ_SVG_FALLBACK}
                <img src="${STATIQ_LOGO_URL}" alt="Statiq" style="position:absolute;inset:0;width:68px;height:68px;border-radius:14px;object-fit:cover" onerror="this.style.display='none'">
              </div>
              <div class="nq-fsr-hdr-info">
                <h2>Sharify Services Private Limited</h2>
                <p><strong>Registered Office:</strong> Building No. 9B, 3rd Floor, DLF Cyber City, Gurugram, Haryana, 122022</p>
              </div>
            </div>
            <div class="nq-fsr-titlebar">Field Service Report</div>

            <div class="nq-fsr-sec">
              <div class="nq-fsr-sech">Ticket &amp; Site Visit Details</div>
              <div class="nq-fsr-grid">
                <div class="nq-fsr-fg"><label>Customer Name</label><input name="custName" value="${esc(cell(rec.custName) || cell(rec.cpo))}"></div>
                <div class="nq-fsr-fg"><label>Site Contact Person</label><input name="contPerson" value="${esc(cell(rec.custName))}"></div>
                <div class="nq-fsr-fg"><label>Charger Name</label><input name="chargerName" value="${esc(cell(rec.charger))}"></div>
                <div class="nq-fsr-fg"><label>Contact Number</label><input type="tel" name="contNum" value="${esc(cell(rec.custNo))}"></div>
                <div class="nq-fsr-fg"><label>Site Address</label><input name="addr" value="${esc(addrFull)}"></div>
                <div class="nq-fsr-fg"><label>Ticket ID</label><input name="tkt" value="${esc(tid)}"></div>
                <div class="nq-fsr-fg"><label>Service Category</label>
                  <select name="srvType"><option value="">Select</option><option>In Warranty (IW)</option><option>Out of Warranty (OW)</option><option>AMC Visit</option><option>Chargeable</option></select>
                </div>
                <div class="nq-fsr-fg"><label>Charger Type</label>
                  <select name="sysType">${chargerOpts.map(o => `<option value="${esc(o)}" ${o === guessedSys ? 'selected' : ''}>${esc(o || 'Select')}</option>`).join('')}</select>
                </div>
                <div class="nq-fsr-fg"><label>Serial No.</label><input name="serialNo" value="${esc(cell(rec.cin))}"></div>
                <div class="nq-fsr-fg"><label>Nature of Call</label>
                  <select name="callType"><option value="">Select</option><option>Installation &amp; Commissioning</option><option selected>Breakdown Repair</option><option>ECN</option><option>Site Survey</option></select>
                </div>
                <div class="nq-fsr-fg"><label>Status</label>
                  <select name="callStatus"><option value="">Select</option><option selected>Completed</option><option>Pending - Parts Required</option><option>Work in Progress</option></select>
                </div>
                <div class="nq-fsr-fg"><label>Service Start</label><input type="datetime-local" name="startDate" value="${toLocalInputIso(start)}"></div>
                <div class="nq-fsr-fg"><label>Service End</label><input type="datetime-local" name="endDate" value="${toLocalInputIso(now)}"></div>
                <div class="nq-fsr-fg"><label>SIM Card Number</label><input type="tel" name="simNum"></div>
              </div>
            </div>

            <div class="nq-fsr-sec">
              <div class="nq-fsr-sech">Power Input Parameters</div>
              <div class="nq-fsr-grid compact">
                <div class="nq-fsr-fg"><label>R to N (V)</label><input name="rn"></div>
                <div class="nq-fsr-fg"><label>Y to N (V)</label><input name="yn"></div>
                <div class="nq-fsr-fg"><label>B to N (V)</label><input name="bn"></div>
                <div class="nq-fsr-fg"><label>PE to N (V)</label><input name="pen"></div>
                <div class="nq-fsr-fg"><label>R to Y (V)</label><input name="ry"></div>
                <div class="nq-fsr-fg"><label>Y to B (V)</label><input name="yb"></div>
                <div class="nq-fsr-fg"><label>B to R (V)</label><input name="br"></div>
                <div class="nq-fsr-fg"><label>Earthing Condition</label><input name="en"></div>
              </div>
            </div>

            <div class="nq-fsr-sec">
              <div class="nq-fsr-sech">Operational Checklist</div>
              <div class="nq-fsr-grid compact">
                <div class="nq-fsr-fg"><label>Mains LED</label><input name="mLED" placeholder="OK / Fault"></div>
                <div class="nq-fsr-fg"><label>Fault LED</label><input name="fLED" placeholder="OK / Fault"></div>
                <div class="nq-fsr-fg"><label>Emergency Switch</label><input name="eStop" placeholder="Working / Not"></div>
                <div class="nq-fsr-fg"><label>SPD Status</label><input name="smr" placeholder="Healthy / Fault"></div>
              </div>
            </div>

            <div class="nq-fsr-sec">
              <div class="nq-fsr-sech">Spares / Components Consumed</div>
              <div class="nq-fsr-tblwrap">
                <table class="nq-fsr-tbl" id="nq-fsr-spares-used">
                  <thead><tr><th>Description</th><th>Serial</th><th>Remark</th><th>Qty</th><th>SKU</th><th></th></tr></thead>
                  <tbody><tr><td><input></td><td><input></td><td><input></td><td><input></td><td><input></td><td><button type="button" class="nq-fsr-delbtn">✕</button></td></tr></tbody>
                </table>
              </div>
              <button type="button" class="nq-fsr-addbtn" data-nq-addrow="nq-fsr-spares-used">+ Add Row</button>

              <div class="nq-fsr-sech" style="margin-top:14px">Defective Components</div>
              <div class="nq-fsr-tblwrap">
                <table class="nq-fsr-tbl" id="nq-fsr-spares-faulty">
                  <thead><tr><th>Description</th><th>Serial</th><th>Remark</th><th>Qty</th><th>SKU</th><th></th></tr></thead>
                  <tbody><tr><td><input></td><td><input></td><td><input></td><td><input></td><td><input></td><td><button type="button" class="nq-fsr-delbtn">✕</button></td></tr></tbody>
                </table>
              </div>
              <button type="button" class="nq-fsr-addbtn" data-nq-addrow="nq-fsr-spares-faulty">+ Add Row</button>

              <div class="nq-fsr-sech" style="margin-top:14px">Power Module Details</div>
              <div class="nq-fsr-tblwrap">
                <table class="nq-fsr-tbl" id="nq-fsr-power-mods" style="min-width:360px">
                  <thead><tr><th>Serial No</th><th>Status</th><th>Remarks</th><th>Action</th></tr></thead>
                  <tbody><tr><td><input></td><td><input></td><td><input></td><td><button type="button" class="nq-fsr-delbtn">Remove</button></td></tr></tbody>
                </table>
              </div>
              <button type="button" class="nq-fsr-addbtn" data-nq-addrow="nq-fsr-power-mods">+ Add Module</button>
            </div>

            <div class="nq-fsr-sec">
              <div class="nq-fsr-sech">Visit Summary</div>
              <div style="display:flex;flex-direction:column;gap:8px">
                <div class="nq-fsr-fg"><label>Detailed Observation</label><textarea name="obs" placeholder="Describe the problem found...">${esc(cell(rec.problem))}</textarea></div>
                <div class="nq-fsr-fg"><label>Action Taken</label><textarea name="action" placeholder="Describe how it was fixed..."></textarea></div>
                <div class="nq-fsr-fg"><label>Recommendations to Customer</label><textarea name="recom" placeholder="Preventive advice for customer..."></textarea></div>
              </div>
            </div>

            <div class="nq-fsr-sec">
              <div class="nq-fsr-sech">Photos (GPS Camera Stamped: Charger Front + Filter + Components + SMR + Display + Fan + Voltage)</div>
              <div class="nq-fsr-grid">
                <div class="nq-fsr-fg">
                  <label style="color:#DC2626">Before Rectification Photos</label>
                  <div class="nq-fsr-camrow">
                    <button type="button" class="nq-fsr-cambtn gps" data-nq-gps-cam="nq-fsr-before-cam">GPS Camera</button>
                    <button type="button" class="nq-fsr-cambtn" data-nq-gal-pick="nq-fsr-before-pick">Gallery / Files</button>
                    <input type="file" id="nq-fsr-before-cam" accept="image/*" capture="environment" data-nq-gal="nq-fsr-before-gal" style="display:none">
                    <input type="file" id="nq-fsr-before-pick" multiple accept="image/*" data-nq-gal="nq-fsr-before-gal" style="display:none">
                  </div>
                  <div class="nq-fsr-gal" id="nq-fsr-before-gal"></div>
                </div>
                <div class="nq-fsr-fg">
                  <label style="color:#16A34A">After Rectification Photos</label>
                  <div class="nq-fsr-camrow">
                    <button type="button" class="nq-fsr-cambtn gps" data-nq-gps-cam="nq-fsr-after-cam">GPS Camera</button>
                    <button type="button" class="nq-fsr-cambtn" data-nq-gal-pick="nq-fsr-after-pick">Gallery / Files</button>
                    <input type="file" id="nq-fsr-after-cam" accept="image/*" capture="environment" data-nq-gal="nq-fsr-after-gal" style="display:none">
                    <input type="file" id="nq-fsr-after-pick" multiple accept="image/*" data-nq-gal="nq-fsr-after-gal" style="display:none">
                  </div>
                  <div class="nq-fsr-gal" id="nq-fsr-after-gal"></div>
                </div>
              </div>
            </div>

            <div class="nq-fsr-sec">
              <div class="nq-fsr-sech">Signatories</div>
              <div class="nq-fsr-grid" style="margin-bottom:10px">
                <div class="nq-fsr-fg"><label>Customer Name</label><input name="sigCustName" value="${esc(cell(rec.custName))}"></div>
                <div class="nq-fsr-fg"><label>Customer Remark</label><input name="sigCustRemark"></div>
                <div class="nq-fsr-fg"><label>Engineer Name</label><input name="sigEngName" value="${esc(cell(rec.eng) || cell(rec.asp))}"></div>
              </div>
              <div style="display:flex;flex-wrap:wrap;gap:12px">
                <div class="nq-fsr-sigbox">
                  <label style="font-size:11px;font-weight:700;color:#475569">Customer Signature</label>
                  <canvas id="nq-fsr-sig-cust" width="350" height="120"></canvas>
                  <div class="nq-fsr-sigbtns">
                    <button type="button" data-nq-clear-sig="nq-fsr-sig-cust">Clear</button>
                    <button type="button" class="sign" data-nq-open-sig="nq-fsr-sig-cust">Sign Large</button>
                  </div>
                </div>
                <div class="nq-fsr-sigbox">
                  <label style="font-size:11px;font-weight:700;color:#475569">Engineer Signature</label>
                  <canvas id="nq-fsr-sig-eng" width="350" height="120"></canvas>
                  <div class="nq-fsr-sigbtns">
                    <button type="button" data-nq-clear-sig="nq-fsr-sig-eng">Clear</button>
                    <button type="button" class="sign" data-nq-open-sig="nq-fsr-sig-eng">Sign Large</button>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
        <div class="nq-fsr-foot">
          <label class="chk"><input type="checkbox" id="nq-fsr-autopost" checked> Auto-post comment</label>
          <button type="button" class="grn" id="nq-fsr-push-btn">PDF + Push to Cristi Comment</button>
          <button type="button" class="pri" id="nq-fsr-pdf-btn">Download PDF</button>
          <button type="button" class="sec" id="nq-fsr-print-btn">Print</button>
          <button type="button" class="sec" id="nq-fsr-html-btn">Save HTML</button>
        </div>
      </div>
      <div id="nq-fsr-sig-modal">
        <div class="box">
          <h4 style="margin:0 0 8px;color:#004AAD">Sign Below</h4>
          <canvas id="nq-fsr-sig-big" width="440" height="200"></canvas>
          <div class="nq-fsr-sigbtns" style="margin-top:10px">
            <button type="button" id="nq-fsr-sig-big-clr">Clear</button>
            <button type="button" class="sign" id="nq-fsr-sig-big-save">Save Signature</button>
            <button type="button" id="nq-fsr-sig-big-cancel">Cancel</button>
          </div>
        </div>
      </div>`;

    document.body.appendChild(modal);
    modal.inert = false;
    modal.removeAttribute('aria-hidden');

    const saveDraft = () => {
      const key = String((modal.querySelector('[name="tkt"]') && modal.querySelector('[name="tkt"]').value) || tid || '').trim();
      if (!key) return;
      const fields = {};
      modal.querySelectorAll('input[name], select[name], textarea[name]').forEach(el => {
        fields[el.name] = el.value;
      });
      const readTbl = id => [...modal.querySelectorAll(`#${id} tbody tr`)].map(tr =>
        [...tr.querySelectorAll('input')].map(i => i.value)
      );
      fsrDraftsByTicket.set(key, {
        fields,
        sparesUsed: readTbl('nq-fsr-spares-used'),
        sparesFaulty: readTbl('nq-fsr-spares-faulty'),
        powerMods: readTbl('nq-fsr-power-mods'),
        beforeImgs: [...modal.querySelectorAll('#nq-fsr-before-gal img')].map(i => i.src),
        afterImgs: [...modal.querySelectorAll('#nq-fsr-after-gal img')].map(i => i.src)
      });
    };

    const restoreDraft = key => {
      const draft = key && fsrDraftsByTicket.get(key);
      if (!draft) return;
      Object.entries(draft.fields || {}).forEach(([name, value]) => {
        const el = modal.querySelector(`[name="${name}"]`);
        if (el && value !== undefined) el.value = value;
      });
      const restoreTbl = (id, rows) => {
        const tbl = modal.querySelector('#' + id);
        if (!tbl || !tbl.tBodies[0] || !rows || !rows.length) return;
        const tbody = tbl.tBodies[0];
        const template = tbody.rows[0].cloneNode(true);
        tbody.innerHTML = '';
        rows.forEach(vals => {
          const tr = template.cloneNode(true);
          [...tr.querySelectorAll('input')].forEach((inp, idx) => { inp.value = vals[idx] || ''; });
          tbody.appendChild(tr);
        });
      };
      restoreTbl('nq-fsr-spares-used', draft.sparesUsed);
      restoreTbl('nq-fsr-spares-faulty', draft.sparesFaulty);
      restoreTbl('nq-fsr-power-mods', draft.powerMods);
      const restoreGal = (id, imgs) => {
        const gal = modal.querySelector('#' + id);
        if (!gal || !imgs) return;
        gal.innerHTML = '';
        imgs.forEach(src => {
          const item = document.createElement('div');
          item.className = 'nq-fsr-gitem';
          item.innerHTML = `<img src="${src}"><button type="button">×</button>`;
          gal.appendChild(item);
        });
      };
      restoreGal('nq-fsr-before-gal', draft.beforeImgs);
      restoreGal('nq-fsr-after-gal', draft.afterImgs);
    };

    if (tid) restoreDraft(tid);

    setupSignatureCanvas(modal.querySelector('#nq-fsr-sig-cust'));
    setupSignatureCanvas(modal.querySelector('#nq-fsr-sig-eng'));
    setupSignatureCanvas(modal.querySelector('#nq-fsr-sig-big'));

    let bigSigTargetId = '';
    const bigModal = modal.querySelector('#nq-fsr-sig-modal');
    const bigCanvas = modal.querySelector('#nq-fsr-sig-big');

    modal.querySelector('#nq-fsr-close').onclick = () => {
      saveDraft();
      modal.remove();
    };

    modal.addEventListener('input', () => saveDraft(), false);
    modal.addEventListener('change', () => saveDraft(), false);
    modal.addEventListener('focusin', e => {
      const el = e.target;
      if (el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT')) {
        setTimeout(() => {
          if (modal.isConnected && el.isConnected) {
            try { el.scrollIntoView({ block: 'center', behavior: 'smooth' }); } catch (err) {}
          }
        }, 240);
      }
    }, false);

    modal.addEventListener('click', async e => {
      const t = e.target;
      const addRowBtn = t.closest('[data-nq-addrow]');
      if (addRowBtn) {
        const tbl = modal.querySelector('#' + addRowBtn.dataset.nqAddrow);
        if (tbl && tbl.tBodies[0] && tbl.tBodies[0].rows[0]) {
          const clone = tbl.tBodies[0].rows[0].cloneNode(true);
          clone.querySelectorAll('input').forEach(i => { i.value = ''; });
          tbl.tBodies[0].appendChild(clone);
          saveDraft();
        }
        return;
      }
      const delBtn = t.closest('.nq-fsr-delbtn');
      if (delBtn) {
        const tr = delBtn.closest('tr');
        const tbody = tr && tr.parentElement;
        if (tbody && tbody.rows.length > 1) tr.remove();
        else if (tr) tr.querySelectorAll('input').forEach(i => { i.value = ''; });
        saveDraft();
        return;
      }
      const clrBtn = t.closest('[data-nq-clear-sig]');
      if (clrBtn) {
        const cv = modal.querySelector('#' + clrBtn.dataset.nqClearSig);
        if (cv) cv.getContext('2d').clearRect(0, 0, cv.width, cv.height);
        return;
      }
      const signBtn = t.closest('[data-nq-open-sig]');
      if (signBtn) {
        bigSigTargetId = signBtn.dataset.nqOpenSig;
        bigCanvas.getContext('2d').clearRect(0, 0, bigCanvas.width, bigCanvas.height);
        bigModal.style.display = 'flex';
        return;
      }
      const rmGal = t.closest('.nq-fsr-gitem button');
      if (rmGal) {
        rmGal.parentElement.remove();
        saveDraft();
      }
    });

    // Keep pointer/key events inside modal so MUI Drawer/Dialog backdrop & FocusTrap never intercept taps
    ['keydown', 'keyup', 'keypress', 'mousedown', 'pointerdown', 'touchstart', 'click'].forEach(evt => {
      modal.addEventListener(evt, e => { e.stopPropagation(); }, false);
    });

    modal.querySelector('#nq-fsr-sig-big-clr').onclick = () => {
      bigCanvas.getContext('2d').clearRect(0, 0, bigCanvas.width, bigCanvas.height);
    };
    modal.querySelector('#nq-fsr-sig-big-cancel').onclick = () => {
      bigModal.style.display = 'none';
      bigSigTargetId = '';
    };
    modal.querySelector('#nq-fsr-sig-big-save').onclick = () => {
      const target = bigSigTargetId && modal.querySelector('#' + bigSigTargetId);
      if (target) {
        const ctx = target.getContext('2d');
        ctx.clearRect(0, 0, target.width, target.height);
        ctx.drawImage(bigCanvas, 0, 0, target.width, target.height);
      }
      bigModal.style.display = 'none';
      bigSigTargetId = '';
    };

    modal.querySelectorAll('[data-nq-gps-cam], [data-nq-gal-pick]').forEach(btn => {
      btn.addEventListener('click', () => {
        const targetId = btn.dataset.nqGpsCam || btn.dataset.nqGalPick;
        const inp = targetId && modal.querySelector('#' + targetId);
        if (inp) inp.click();
      });
    });

    modal.querySelectorAll('input[type="file"][data-nq-gal]').forEach(inp => {
      inp.addEventListener('change', async () => {
        const gal = modal.querySelector('#' + inp.dataset.nqGal);
        if (!gal || !inp.files) return;
        for (const f of Array.from(inp.files)) {
          if (!f.type.startsWith('image/')) continue;
          const url = await compressImageToDataUrl(f);
          if (!url) continue;
          const item = document.createElement('div');
          item.className = 'nq-fsr-gitem';
          item.innerHTML = `<img src="${url}"><button type="button">×</button>`;
          gal.appendChild(item);
        }
        inp.value = '';
        saveDraft();
      });
    });

    const getTicketKey = () => {
      const tktInput = modal.querySelector('input[name="tkt"]');
      return (tktInput && tktInput.value.trim()) || tid || 'Report';
    };

    modal.querySelector('#nq-fsr-print-btn').onclick = () => {
      const job = `FSR_${getTicketKey()}`;
      if (hasBridge() && typeof window.AndroidBridge.printFsrFromJson === 'function') {
        const jsonData = JSON.stringify(collectFsrData(modal));
        window.AndroidBridge.printFsrFromJson(jsonData, job);
        say('Opening A4 Print / Save PDF…');
      } else if (hasBridge() && typeof window.AndroidBridge.printHtmlReport === 'function') {
        const html = collectFsrHtml(modal);
        window.AndroidBridge.printHtmlReport(html, job);
        say('Opening Print / Save PDF…');
      } else {
        const html = collectFsrHtml(modal);
        const w = window.open('', '_blank');
        if (w) { w.document.write(html); w.document.close(); w.print(); }
        else window.print();
      }
    };

    modal.querySelector('#nq-fsr-html-btn').onclick = () => {
      const html = collectFsrHtml(modal);
      const name = `FSR_${getTicketKey()}_${new Date().toISOString().slice(0, 10)}.html`;
      if (hasBridge() && typeof window.AndroidBridge.saveBase64File === 'function') {
        window.AndroidBridge.saveBase64File(utf8ToBase64(html), name, 'text/html');
        say(`Saved ${name}`);
      } else {
        const a = document.createElement('a');
        a.href = URL.createObjectURL(new Blob([html], { type: 'text/html' }));
        a.download = name;
        a.click();
      }
    };

    modal.querySelector('#nq-fsr-refill-btn').onclick = () => {
      applyCristiPrefill(modal, getTicketKey(), sourceContainer, false);
      say('Auto-filled available Cristi data');
    };

    const startPdfJob = (actionMode, btnEl, defaultLabel) => {
      const key = getTicketKey();
      const fileName = `FSR_${key.replace(/[^a-z0-9_-]/gi, '_')}_${new Date().toISOString().slice(0, 10)}.pdf`;
      const summaryText = collectFsrCommentSummary(modal, fileName);
      const autoPost = !!(modal.querySelector('#nq-fsr-autopost') && modal.querySelector('#nq-fsr-autopost').checked);
      const canUseJsonPdf = hasBridge() && typeof window.AndroidBridge.generateFsrPdfFromJson === 'function';
      const canUseHtmlPdf = hasBridge() && typeof window.AndroidBridge.generateFsrPdf === 'function';

      if (canUseJsonPdf || canUseHtmlPdf) {
        btnEl.disabled = true;
        btnEl.textContent = 'Generating A4 PDF…';
        const cbId = 'fsr_' + Date.now() + '_' + Math.random().toString(36).slice(2, 7);
        fsrCallbacks.set(cbId, {
          modal,
          btnEl,
          defaultLabel,
          mode: actionMode,
          ticketKey: key,
          sourceContainer,
          summaryText,
          autoPost
        });
        if (canUseJsonPdf) {
          const jsonData = JSON.stringify(collectFsrData(modal));
          window.AndroidBridge.generateFsrPdfFromJson(jsonData, fileName, cbId);
        } else {
          const html = collectFsrHtml(modal);
          window.AndroidBridge.generateFsrPdf(html, fileName, cbId);
        }
      } else {
        const html = collectFsrHtml(modal);
        if (actionMode === 'push_comment') {
          modal.remove();
          pushFsrToCristiComment(summaryText, null, autoPost);
        } else {
          say('Opening Print to Save PDF…');
          const w = window.open('', '_blank');
          if (w) { w.document.write(html); w.document.close(); w.print(); }
        }
      }
    };

    modal.querySelector('#nq-fsr-pdf-btn').onclick = () => {
      startPdfJob('download', modal.querySelector('#nq-fsr-pdf-btn'), 'Download PDF');
    };

    modal.querySelector('#nq-fsr-push-btn').onclick = () => {
      startPdfJob('push_comment', modal.querySelector('#nq-fsr-push-btn'), 'PDF + Push to Cristi Comment');
    };
  }

  /* =====================================================================
     14. MANUAL REFRESH, SPA NAVIGATION & NATIVE API (Zero Auto-Refresh)
     ===================================================================== */
  let autoT;
  function setAuto() {
    clearInterval(autoT);
    // Intentionally manual-only unless explicitly enabled inside the page
    if (pref.auto > 0) {
      autoT = setInterval(() => {
        if (!scanning && !opening && !drawerOpen() &&
            restoreSearch === null &&
            document.visibilityState === 'visible' &&
            root.isConnected) {
          scan();
        }
      }, pref.auto * 60000);
    }
  }

  // Unlock copy / paste / selectstart across restrictive page handlers
  ['copy', 'cut', 'paste', 'selectstart', 'contextmenu'].forEach(evt => {
    document.addEventListener(evt, e => { e.stopPropagation(); }, false);
  });

  let lastKey = '', tmr = null;

  function tick() {
    mountNav();
    paintNav();
    watchDrawer();

    if (!onComplaints()) {
      if (root.isConnected) root.remove();
      host = null;
      return;
    }

    try { applyLayout(false); } catch (e) {}

    if (!root.isConnected) {
      if (mount()) render();
      return;
    }

    if (host) {
      [...host.children].forEach(ch => {
        if (ch !== root && view === 'noc' && !ch.classList.contains('nq-hide')) {
          ch.classList.add('nq-hide');
        }
      });
    }

    if (scanning || view === 'noc') return;

    const k = firstId();
    if (k !== lastKey) {
      lastKey = k;
      syncVisible();
      render();
    } else {
      paintGrid();
    }
  }

  new MutationObserver(() => {
    if (document.hidden || tmr) return;
    tmr = setTimeout(() => {
      tmr = null;
      try { tick(); } catch (e) { console.warn('[NOC]', e); }
    }, 500);
  }).observe(document.body, { childList: true, subtree: true });

  // Expose native Android control API
  window.__NQ_API__ = {
    setViewMode(isDesktop) {
      const desk = !!isDesktop;
      document.body.classList.toggle('nq-desktop-mode', desk);
      document.body.classList.toggle('nq-mobile-mode', !desk);
      let vp = document.querySelector('meta[name="viewport"]');
      if (!vp) {
        vp = document.createElement('meta');
        vp.name = 'viewport';
        document.head.appendChild(vp);
      }
      vp.content = desk
        ? 'width=1280, initial-scale=0.35, minimum-scale=0.2, maximum-scale=5.0, user-scalable=yes'
        : 'width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes';
      openMultiKey = '';
      setTimeout(() => {
        window.dispatchEvent(new Event('resize'));
        try { applyLayout(true); } catch (e) {}
        try { if (root.isConnected) render(); } catch (e) {}
      }, 120);
    },
    setView(v) {
      if (onComplaints()) setView(v);
      else {
        sessionStorage.setItem(VIEWKEY, v);
        view = v;
        location.href = '/Complaints';
      }
    },
    toggleView() {
      this.setView(view === 'noc' ? 'complaints' : 'noc');
    },
    refreshData() {
      if (onComplaints()) scan();
    },
    openComplaint(id) {
      if (onComplaints()) openComplaint(id);
    },
    openFsrBuilder(id) {
      openFsrModal(id || '');
    },
    onFsrPdfGenerated(cbId, fileName, base64Pdf, errMsg) {
      const ctx = fsrCallbacks.get(cbId);
      fsrCallbacks.delete(cbId);
      if (ctx && ctx.btnEl) {
        ctx.btnEl.disabled = false;
        ctx.btnEl.textContent = ctx.defaultLabel || 'Download PDF';
      }
      if (errMsg || !base64Pdf) {
        say('FSR PDF error: ' + (errMsg || 'failed'));
        return;
      }
      try {
        const file = base64ToPdfFile(base64Pdf, fileName || 'FSR_Report.pdf');
        const tKey = (ctx && ctx.ticketKey) || (drawerSeen && drawerSeen.id) || '';
        const summary = (ctx && ctx.summaryText) || `Field Service Report: ${file.name}`;
        if (tKey) lastFsrByTicket.set(tKey, { file, fileName: file.name, summary });

        const targetInput = (pendingAttachTargetInput && pendingAttachTargetInput.isConnected)
          ? pendingAttachTargetInput
          : findBestAttachInput(ctx && ctx.sourceContainer);
        pendingAttachTargetInput = null;

        const attached = attachFileToInput(targetInput, file);
        injectServiceVisitFsrBars(tKey);
        watchDrawer();

        if (ctx && ctx.mode === 'push_comment') {
          if (ctx.modal && ctx.modal.isConnected) ctx.modal.remove();
          pushFsrToCristiComment(summary, file, !!ctx.autoPost);
        } else {
          say(
            attached
              ? `${file.name} downloaded & attached to Service Visit!`
              : `${file.name} saved to Downloads/CristalinaNOC`,
            3500
          );
        }
      } catch (e) {
        say('Saved PDF, attach manually from Downloads');
      }
    },
    closeDrawer() {
      const p = cdPaper();
      if (!p) return false;
      const closeBtn = p.querySelector('button[aria-label*="close" i], button svg[data-testid*="Close"]')?.closest('button');
      if (closeBtn) { closeBtn.click(); return true; }
      const bd = document.querySelector('.MuiBackdrop-root');
      if (bd) { bd.click(); return true; }
      return false;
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
    },
    getStatus() {
      const b = onComplaints() ? base() : [];
      return {
        mounted: root.isConnected,
        onComplaints: onComplaints(),
        view,
        totalOpen: b.length,
        overdueCount: b.filter(r => r.over).length,
        dueTodayCount: b.filter(r => r.planStatus === 'Due Today').length,
        newCount: b.filter(r => r.isNew).length,
        scannedAt: scannedAt || 0,
        mode
      };
    }
  };

  tick();
})();
