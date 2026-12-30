/* ============================================================
   UOP Lightweight Frontend — shared runtime
   - fetch wrapper (session + CSRF cookie)
   - auth state (/api/auth/me)
   - dev-mode detection (/api/dev/ping)
   - formatters (bytes, percent, numbers, relative time)
   - universal metric-card visualizer
   ============================================================ */

const UOP = {
  me: null,
  isDev: false,

  /** Fetch wrapper. Returns { ok, status, data }. Never throws. */
  async api(method, path, body) {
    const opts = { method, credentials: 'same-origin', headers: {} };
    if (body !== undefined && body !== null) {
      opts.headers['Content-Type'] = 'application/json';
      opts.body = JSON.stringify(body);
    }
    const csrf = UOP.csrfToken();
    if (csrf && method !== 'GET' && method !== 'HEAD') {
      opts.headers['X-XSRF-TOKEN'] = csrf;
    }
    try {
      const res = await fetch(path, opts);
      const text = await res.text();
      let data = null;
      if (text) {
        try { data = JSON.parse(text); } catch { data = text; }
      }
      return { ok: res.ok, status: res.status, data };
    } catch (err) {
      return { ok: false, status: 0, data: { message: err.message } };
    }
  },

  /** Reads the XSRF-TOKEN cookie set by the backend (prod CSRF mode). */
  csrfToken() {
    const m = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
    return m ? decodeURIComponent(m[1]) : null;
  },

  /** Loads session state and dev-mode flag. Safe to call once per page. */
  async init() {
    const me = await UOP.api('GET', '/api/auth/me');
    UOP.me = me.ok ? me.data : null;
    UOP.isDev = false;
    if (UOP.me) {
      const ping = await UOP.api('GET', '/api/dev/ping');
      UOP.isDev = ping.ok && ping.data === 'pong';
    }
    return UOP.me;
  },

  isAdmin() {
    return !!UOP.me && UOP.me.role === 'ADMIN';
  },

  /** Redirects to home when the user is not logged in. */
  requireAuth() {
    if (!UOP.me) {
      window.location.replace('/ui');
      return false;
    }
    return true;
  },

  esc(v) {
    if (v === null || v === undefined) return '';
    return String(v)
      .replace(/&/g, '&' + 'amp;')
      .replace(/</g, '&' + 'lt;')
      .replace(/>/g, '&' + 'gt;')
      .replace(/"/g, '&' + 'quot;')
      .replace(/'/g, '&' + '#39;');
  },

  toast(msg, type) {
    let stack = document.getElementById('toast-stack');
    if (!stack) {
      stack = document.createElement('div');
      stack.id = 'toast-stack';
      document.body.appendChild(stack);
    }
    const el = document.createElement('div');
    el.className = 'toast ' + (type || '');
    el.textContent = msg;
    stack.appendChild(el);
    setTimeout(() => el.remove(), 4200);
  },

  copyText(text) {
    if (navigator.clipboard && window.isSecureContext) {
      return navigator.clipboard.writeText(text).then(
        () => UOP.toast('Copied to clipboard', 'ok'));
    }
    const ta = document.createElement('textarea');
    ta.value = text;
    document.body.appendChild(ta);
    ta.select();
    document.execCommand('copy');
    ta.remove();
    UOP.toast('Copied to clipboard', 'ok');
    return Promise.resolve();
  },

  /* ---------------- formatters ---------------- */

  fmtBytes(n) {
    const units = ['B', 'KB', 'MB', 'GB', 'TB', 'PB'];
    let v = Number(n), i = 0;
    while (v >= 1024 && i < units.length - 1) { v /= 1024; i++; }
    return (i === 0 ? v : v.toFixed(2)) + ' ' + units[i];
  },

  fmtNum(n) {
    const v = Number(n);
    if (!isFinite(v)) return String(n);
    if (Number.isInteger(v) && Math.abs(v) >= 1e6) return v.toLocaleString();
    if (!Number.isInteger(v)) return v.toFixed(2);
    return String(v);
  },

  /** Formats a metric value from its descriptor metadata. */
  fmtMetricValue(metric, value) {
    if (value === null || value === undefined) return '—';
    if (typeof value === 'boolean') return value ? 'true' : 'false';
    if (typeof value === 'string') return value;
    const n = Number(value);
    if (!isFinite(n)) return String(value);
    const unit = (metric.unit || '').toLowerCase();
    const name = (metric.name || '').toLowerCase();
    if (unit === 'bytes' || name.endsWith('_bytes')) return UOP.fmtBytes(n);
    if (unit === 'percent' || name.endsWith('_percent')) return n.toFixed(2) + '%';
    return UOP.fmtNum(n);
  },

  relTime(iso) {
    if (!iso) return '—';
    const then = new Date(iso).getTime();
    if (!isFinite(then)) return '—';
    const s = Math.max(0, Math.floor((Date.now() - then) / 1000));
    if (s < 5) return 'just now';
    if (s < 60) return s + 's ago';
    if (s < 3600) return Math.floor(s / 60) + 'm ago';
    if (s < 86400) return Math.floor(s / 3600) + 'h ago';
    return Math.floor(s / 86400) + 'd ago';
  },

  /* ---------------- universal metric-card visualizer ----------------
     Input: descriptor-view JSON (metrics + entries) and observations
     (metric, value, valueType, context{key:value}, observedAt).

     For every metric the card count follows the group-by: e.g. disk
     metrics grouped by "mount" produce one card per distinct mount
     value seen in the observations. The card presentation is chosen
     from the metric's metadata (metricType, valueType, unit) — never
     from the metric name — so custom collectors work out of the box.
  */

  /** Parses descriptor entries into { metricName -> {demandedContext[], groupBy, defaultGroupBy} }. */
  metricMetaFromEntries(entries) {
    const meta = {};
    (entries || []).forEach((e) => {
      let m = e.key.match(/^metric\.(.+)\.demanded_context$/);
      if (m) {
        (meta[m[1]] = meta[m[1]] || {}).demandedContext =
          (e.value || '').split(',').map((s) => s.trim()).filter(Boolean);
        return;
      }
      m = e.key.match(/^metric\.(.+)\.group_by$/);
      if (m) {
        (meta[m[1]] = meta[m[1]] || {}).defaultGroupBy = e.value || '';
      }
    });
    return meta;
  },

  /**
   * Renders telemetry cards into `container`.
   * Groups metrics by collector (derived from metric name prefix before first dot).
   * Returns the number of cards rendered.
   */
  renderMetricCards(container, descriptorView, observations) {
    const metrics = (descriptorView && descriptorView.metrics) || [];
    const meta = UOP.metricMetaFromEntries(descriptorView && descriptorView.entries);
    const obs = observations || [];

    // Group metrics by collector (name prefix before first dot).
    const byCollector = new Map();
    metrics.forEach((metric) => {
      const collector = metric.name.indexOf('.') > 0
        ? metric.name.substring(0, metric.name.indexOf('.'))
        : 'other';
      if (!byCollector.has(collector)) byCollector.set(collector, []);
      byCollector.get(collector).push(metric);
    });

    let html = '';
    let count = 0;

    byCollector.forEach((collectorMetrics, collector) => {
      const dispName = collector.charAt(0).toUpperCase() + collector.slice(1);
      html += '<div class="collector-group">';
      html += '<div class="collector-header">';
      html += '<span class="collector-name">' + UOP.esc(dispName) + '</span>';
      html += '<span class="collector-count">' + collectorMetrics.length + ' metric' + (collectorMetrics.length !== 1 ? 's' : '') + '</span>';
      html += '</div>';
      html += '<div class="collector-cards">';

      collectorMetrics.forEach((metric) => {
        const m = meta[metric.name] || {};
        const groupKey = m.defaultGroupBy || (m.demandedContext && m.demandedContext[0]) || null;
        const rows = obs.filter((o) => o.metric === metric.name);

        // Group observations by the group-by context value.
        let groups;
        if (groupKey) {
          const byValue = new Map();
          rows.forEach((o) => {
            const key = (o.context && o.context[groupKey]) || '';
            if (!byValue.has(key)) byValue.set(key, []);
            byValue.get(key).push(o);
          });
          groups = [...byValue.entries()];
        } else {
          groups = rows.length ? [['', rows]] : [];
        }

        if (!groups.length) {
          // No data yet: still show one placeholder card per metric.
          html += UOP._metricCard(metric, null, null, groupKey ? '(no data)' : '');
          count += 1;
          return;
        }

        groups.forEach(([groupValue, groupRows]) => {
          html += UOP._metricCard(metric, groupRows, groupValue, groupKey);
          count += 1;
        });
      });

      html += '</div>'; // collector-cards
      html += '</div>'; // collector-group
    });

    container.innerHTML = html || '<div class="empty">No metrics in this monitor\'s descriptor.</div>';
    return count;
  },

  /** Builds the HTML for one metric card (universal, metadata-driven). */
  _metricCard(metric, rows, groupValue, groupKey) {
    const contextLabel = groupKey
      ? (groupKey + '=' + (groupValue === '' ? '—' : groupValue))
      : '';

    if (!rows) {
      return '<div class="metric-card">'
        + '<div class="m-head"><div class="m-name">' + UOP.esc(metric.name) + '</div></div>'
        + '<div class="m-context">' + UOP.esc(contextLabel) + '</div>'
        + '<div class="m-value" style="color:var(--text-faint)">—</div>'
        + '</div>';
    }

    const latest = rows[0]; // observations arrive sorted newest-first
    const value = latest.value;
    const vType = (metric.valueType || latest.valueType || '').replace('VALUE_TYPE_', '').toLowerCase();
    const mType = (metric.metricType || '').replace('METRIC_TYPE_', '').toUpperCase();

    let valueHtml = '';
    let bodyHtml = '';

    const isNumeric = typeof value === 'number';
    const isBool = typeof value === 'boolean' || vType === 'bool';
    const isString = typeof value === 'string' || vType === 'string';
    const unit = (metric.unit || '').toLowerCase();
    const isPercent = unit === 'percent';
    const isBytes = unit === 'bytes';

    if (isBool) {
      const on = value === true || value === 'true';
      valueHtml = '<span class="badge ' + (on ? 'ok' : 'err') + '">' + (on ? 'TRUE' : 'FALSE') + '</span>';
    } else if (mType === 'INFO' || (isString && !isNumeric)) {
      valueHtml = '<div class="m-info">' + UOP.esc(value) + '</div>';
    } else {
      const formatted = UOP.fmtMetricValue(metric, value);
      let cls = '';
      if (isPercent && typeof value === 'number' && value >= 90) cls = 'bad';
      else if (isPercent && typeof value === 'number' && value >= 75) cls = 'warn';
      valueHtml = '<div class="m-value ' + cls + '">' + UOP.esc(formatted) + '</div>';
    }

    // Presentation extras, again purely metadata-driven:
    if (isPercent && typeof value === 'number') {
      const pct = Math.max(0, Math.min(100, value));
      const cls = pct >= 90 ? 'bad' : (pct >= 75 ? 'warn' : '');
      bodyHtml += '<div class="gauge"><span class="' + cls + '" style="width:' + pct + '%"></span></div>';
    }

    const numericSeries = rows
      .filter((r) => typeof r.value === 'number')
      .map((r) => r.value)
      .reverse(); // oldest -> newest
    if (numericSeries.length >= 3 && (isNumeric || vType === 'double' || vType === 'int64' || vType === 'uint64')) {
      bodyHtml += UOP._sparkline(numericSeries, isBytes);
    }

    if (mType === 'COUNTER' && rows.length >= 2) {
      const prev = rows[1].value;
      const delta = typeof value === 'number' && typeof prev === 'number' ? value - prev : null;
      if (delta !== null) {
        bodyHtml += '<div class="m-time">Δ ' + UOP.esc(UOP.fmtMetricValue(metric, delta)) + ' since previous</div>';
      }
    }

    return '<div class="metric-card">'
      + '<div class="m-head"><div class="m-name">' + UOP.esc(metric.name) + '</div>'
      + '<span class="m-unit">' + UOP.esc(metric.unit || mType.toLowerCase()) + '</span></div>'
      + (contextLabel ? '<div class="m-context">' + UOP.esc(contextLabel) + '</div>' : '')
      + valueHtml
      + bodyHtml
      + '<div class="m-time">Last: ' + UOP.esc(UOP.relTime(latest.observedAt)) + '</div>'
      + '</div>';
  },

  /** Minimal SVG area sparkline. */
  _sparkline(values, isBytes) {
    const W = 240, H = 42, P = 3;
    const min = Math.min(...values);
    const max = Math.max(...values);
    const span = max - min || 1;
    const step = (W - P * 2) / Math.max(1, values.length - 1);
    const pts = values.map((v, i) => {
      const x = P + i * step;
      const y = H - P - ((v - min) / span) * (H - P * 2);
      return x.toFixed(1) + ',' + y.toFixed(1);
    }).join(' ');
    const area = P + ',' + (H - P) + ' ' + pts + ' ' + (W - P) + ',' + (H - P);
    const last = values[values.length - 1];
    const nearMax = isBytes ? last >= max - span * 0.15 : false;
    const stroke = nearMax ? 'var(--red)' : 'var(--accent)';
    return '<svg class="spark" viewBox="0 0 ' + W + ' ' + H + '" preserveAspectRatio="none">'
      + '<polygon points="' + area + '" fill="var(--accent-soft)"></polygon>'
      + '<polyline points="' + pts + '" fill="none" stroke="' + stroke
      + '" stroke-width="1.6" vector-effect="non-scaling-stroke"></polyline></svg>';
  },
};

/** Logs the user out and returns to the login screen. */
UOP.logout = async function () {
  await UOP.api('POST', '/api/auth/logout');
  window.location.replace('/ui');
};

/** Shared page bootstrap: loads session, paints sidebar chrome. */
UOP.boot = async function (active) {
  await UOP.init();
  const chip = document.getElementById('user-chip');
  if (chip && UOP.me) chip.textContent = UOP.me.email;
  if (UOP.isAdmin()) {
    const navUsers = document.getElementById('nav-users');
    if (navUsers) navUsers.style.display = '';
  }
  if (UOP.isDev) {
    const navDev = document.getElementById('nav-dev');
    if (navDev) navDev.style.display = '';
  }
  return UOP.me;
};

/* ============================================================
   Descriptor / retention / config-editor helpers (shared)
   ============================================================ */

/** PATCH descriptor entries (+ removals) for a monitor at `apiPath`. */
UOP.patchDescriptor = async function (apiPath, entries, removeKeys) {
  return await UOP.api('PATCH', apiPath + '/descriptor', {
    entries: entries || [],
    removeKeys: removeKeys || []
  });
};

/** GET retention policy for a monitor at `apiPath`. */
UOP.getRetention = async function (apiPath) {
  return await UOP.api('GET', apiPath + '/retention');
};

/** PUT retention policy for a monitor at `apiPath`. */
UOP.putRetention = async function (apiPath, days) {
  return await UOP.api('PUT', apiPath + '/retention', { retentionDays: days });
};

/** Build HTML inputs for a single config definition (type-aware). */
UOP.configInputHtml = function (cfg) {
  const type = (cfg.type || '').toUpperCase();
  const def = cfg.defaultValue || '';
  const key = UOP.esc(cfg.key);
  switch (type) {
    case 'BOOL':
      return '<select class="config-input" data-key="' + key + '">'
        + '<option value="true"' + (def === 'true' ? ' selected' : '') + '>true</option>'
        + '<option value="false"' + (def === 'false' ? ' selected' : '') + '>false</option>'
        + '</select>';
    case 'STRING_LIST':
      return '<textarea class="config-input" data-key="' + key + '" rows="2">' + UOP.esc(def) + '</textarea>';
    case 'INT':
      return '<input type="number" class="config-input" data-key="' + key + '" value="' + UOP.esc(def) + '"/>';
    case 'DOUBLE':
      return '<input type="number" step="any" class="config-input" data-key="' + key + '" value="' + UOP.esc(def) + '"/>';
    default:
      return '<input type="text" class="config-input" data-key="' + key + '" value="' + UOP.esc(def) + '"/>';
  }
};

/** Render the full config editor block for one collector. */
UOP.renderCollectorConfig = function (c) {
  const config = c.config || [];
  if (!config.length) return '';
  let html = '<div class="config-fields" style="display:none;margin-top:6px;padding:8px 12px;border:1px solid var(--border);border-radius:6px;background:var(--bg-inset)">';
  config.forEach((cfg) => {
    const required = cfg.required ? ' <span class="req" style="color:var(--red);font-weight:bold">*</span>' : '';
    html += '<div class="config-field" style="margin:6px 0">'
      + '<label style="display:flex;flex-direction:column;gap:2px">'
      + UOP.esc(cfg.key) + required
      + '<span class="sub" style="color:var(--text-faint);font-size:11px">' + UOP.esc(cfg.type) + ' · ' + UOP.esc(cfg.description || '') + '</span>'
      + UOP.configInputHtml(cfg)
      + '</label></div>';
  });
  html += '</div>';
  return html;
};

/** Collect collectorConfig from checked collector blocks in the DOM. */
UOP.collectCollectorConfig = function () {
  const collectorConfig = {};
  document.querySelectorAll('.collector-cb:checked').forEach((b) => {
    const block = b.closest('.collector-block');
    const cfg = {};
    block.querySelectorAll('.config-input').forEach((inp) => {
      cfg[inp.dataset.key] = inp.value;
    });
    collectorConfig[b.value] = cfg;
  });
  return collectorConfig;
};
