'use strict';

// Same origin when the page is served by Spring Boot. When it is opened straight from
// disk or from a separate dev server (Live Server, IntelliJ preview...), call the backend
// on localhost:8080 instead; CORS (WebConfig) allows those origins.
const DEV_SERVER_PORTS = ['3000', '5500', '63342'];
const API_BASE = (location.protocol === 'file:' || DEV_SERVER_PORTS.includes(location.port))
    ? 'http://localhost:8080/api/news'
    : '/api/news';

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
const PERIOD_RE = /^\d{4}-\d{2}$/;
const DATE_MSG = 'Error: Invalid date provided. Please use the YYYY-MM-DD format with valid values.';
const PERIOD_MSG = 'Error: Invalid date provided. Please use the YYYY-MM format with valid values.';

const $ = (id) => document.getElementById(id);

// ---------------------------------------------------------------- API helper

class ApiError extends Error {
    constructor(message, status) { super(message); this.status = status; }
}

/** GET a path under API_BASE with query params; returns parsed JSON or throws ApiError. */
async function api(path, params = {}, { signal } = {}) {
    const qs = new URLSearchParams(params).toString();
    let res;
    try {
        res = await fetch(`${API_BASE}${path}${qs ? '?' + qs : ''}`, { signal });
    } catch (e) {
        if (e.name === 'AbortError') throw e;
        throw new ApiError('Cannot reach the server. Is the backend running on port 8080?', 0);
    }
    let body = null;
    try { body = await res.json(); } catch { /* non-JSON body */ }
    if (!res.ok) {
        throw new ApiError(body?.message || `Request failed (${res.status} ${res.statusText}).`, res.status);
    }
    return body;
}

// ---------------------------------------------------------------- UI helpers

function escapeHtml(s) {
    return String(s ?? '').replace(/[&<>"']/g, (c) =>
        ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

function setStatus(el, kind, html) {
    el.className = 'status' + (kind ? ' ' + kind : '');
    el.innerHTML = html;
}
const loading = (el, text = 'Loading…') => setStatus(el, '', `<span class="spinner"></span>${escapeHtml(text)}`);
const showError = (el, msg) => setStatus(el, 'error', escapeHtml(msg));

function markInvalid(inputs, bad) {
    inputs.forEach((i) => i.classList.toggle('invalid', bad.includes(i)));
}

/** Disable a form's submit button while a request runs. */
async function busy(form, fn) {
    const btn = form.querySelector('button[type=submit]');
    btn.disabled = true;
    try { return await fn(); } finally { btn.disabled = false; }
}

/** The data's source field looks like "uri: x.com, title: Name, importance: 123"; show just the name. */
function sourceName(raw) {
    if (!raw) return '';
    const m = /title:\s*([^,]+)/.exec(raw) || /uri:\s*([^,]+)/.exec(raw);
    return m ? m[1].trim() : raw;
}

function formatDate(iso) {
    if (!iso) return '—';
    const [y, m, d] = iso.split('-').map(Number);
    return new Date(y, m - 1, d).toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' });
}

/** Renders article summaries as clickable rows that open the detail modal. */
function renderArticles(listEl, articles) {
    listEl.innerHTML = articles.map((a, i) => `
        <li class="result">
            <button type="button" data-id="${escapeHtml(a.id)}">
                <div class="result-title">${i + 1}. ${escapeHtml(a.title)}</div>
                <div class="result-meta">
                    <span>${escapeHtml(formatDate(a.date))}</span>
                    ${a.source ? `<span>${escapeHtml(sourceName(a.source))}</span>` : ''}
                    <span>ID ${escapeHtml(a.id)}</span>
                </div>
            </button>
        </li>`).join('');
}

document.addEventListener('click', (e) => {
    const btn = e.target.closest('.result button[data-id]');
    if (btn) openArticle(btn.dataset.id);
});

// ---------------------------------------------------------------- Tabs

const tabs = [...document.querySelectorAll('.tab')];
function showPanel(name, focus = true) {
    tabs.forEach((t) => {
        const on = t.dataset.panel === name;
        t.classList.toggle('active', on);
        t.setAttribute('aria-selected', on);
        if (on) t.scrollIntoView({ block: 'nearest', inline: 'nearest' }); // keep it visible on narrow screens
    });
    document.querySelectorAll('.panel').forEach((p) => {
        const on = p.id === 'panel-' + name;
        p.hidden = !on;
        p.classList.toggle('active', on);
    });
    if (name === 'stats') loadStats();
    if (focus) document.querySelector(`#panel-${name} input`)?.focus();
    history.replaceState(null, '', '#' + name);
}
tabs.forEach((t) => t.addEventListener('click', () => showPanel(t.dataset.panel)));

// ---------------------------------------------------------------- Header / health

async function loadHeader() {
    const status = $('apiStatus');
    try {
        const { totalArticles } = await api('/status/article-count');
        $('headerCount').textContent = `${totalArticles.toLocaleString()} articles indexed`;
        status.className = 'api-status up';
        status.querySelector('.api-status-text').textContent = 'API online';
    } catch (e) {
        $('headerCount').textContent = 'Backend unavailable';
        status.className = 'api-status down';
        status.querySelector('.api-status-text').textContent = 'API offline';
    }
}

// ---------------------------------------------------------------- Keyword search

const searchInput = $('searchInput');
const acList = $('acList');

$('searchForm').addEventListener('submit', (e) => {
    e.preventDefault();
    closeSuggestions();
    runSearch();
});

async function runSearch() {
    const status = $('searchStatus');
    const list = $('searchResults');
    const query = searchInput.value.trim();
    list.innerHTML = '';
    if (!query) {
        markInvalid([searchInput], [searchInput]);
        return showError(status, 'Error: Please enter at least one keyword.');
    }
    markInvalid([searchInput], []);
    loading(status, 'Searching…');
    await busy($('searchForm'), async () => {
        try {
            const data = await api('/search', { query });
            if (data.count === 0) {
                setStatus(status, 'empty', 'No articles found.');
            } else {
                setStatus(status, '', `${data.count} article${data.count === 1 ? '' : 's'} contain all of: <strong>${escapeHtml(query)}</strong>`);
                renderArticles(list, data.results);
            }
        } catch (err) { showError(status, err.message); }
    });
}

// ---------------------------------------------------------------- Autocomplete

let acTimer = null;
let acController = null;
let acItems = [];
let acIndex = -1;

/** The word under construction: the text after the last space. */
function currentWord() {
    const v = searchInput.value;
    return /\s$/.test(v) ? '' : v.split(/\s+/).pop();
}

searchInput.addEventListener('input', () => {
    clearTimeout(acTimer);
    const prefix = currentWord();
    if (!prefix) return closeSuggestions();
    acTimer = setTimeout(() => fetchSuggestions(prefix), 120);
});

async function fetchSuggestions(prefix) {
    acController?.abort();
    acController = new AbortController();
    try {
        const data = await api('/autocomplete', { prefix }, { signal: acController.signal });
        if (prefix !== currentWord()) return; // user kept typing
        renderSuggestions(prefix, data.suggestions);
    } catch (e) {
        if (e.name !== 'AbortError') closeSuggestions();
    }
}

function renderSuggestions(prefix, words) {
    acItems = words;
    acIndex = -1;
    if (!words.length) return closeSuggestions();
    const p = prefix.toLowerCase();
    acList.innerHTML = words.map((w, i) => {
        const head = w.toLowerCase().startsWith(p) ? w.slice(0, p.length) : '';
        return `<li role="option" id="ac-${i}" data-i="${i}"><span class="match">${escapeHtml(head)}</span>${escapeHtml(w.slice(head.length))}</li>`;
    }).join('');
    acList.hidden = false;
    searchInput.setAttribute('aria-expanded', 'true');
}

function closeSuggestions() {
    acList.hidden = true;
    acList.innerHTML = '';
    acItems = [];
    acIndex = -1;
    searchInput.setAttribute('aria-expanded', 'false');
    searchInput.removeAttribute('aria-activedescendant');
}

function highlight(i) {
    acIndex = i;
    [...acList.children].forEach((li, j) => li.classList.toggle('active', j === i));
    if (i >= 0) {
        searchInput.setAttribute('aria-activedescendant', 'ac-' + i);
        acList.children[i].scrollIntoView({ block: 'nearest' });
    }
}

/** Replace the word being typed with the chosen suggestion. */
function acceptSuggestion(i) {
    const words = searchInput.value.split(/\s+/);
    words[words.length - 1] = acItems[i];
    searchInput.value = words.join(' ') + ' ';
    closeSuggestions();
    searchInput.focus();
}

searchInput.addEventListener('keydown', (e) => {
    if (acList.hidden) return;
    if (e.key === 'ArrowDown') { e.preventDefault(); highlight((acIndex + 1) % acItems.length); }
    else if (e.key === 'ArrowUp') { e.preventDefault(); highlight((acIndex - 1 + acItems.length) % acItems.length); }
    else if (e.key === 'Enter' && acIndex >= 0) { e.preventDefault(); acceptSuggestion(acIndex); }
    else if (e.key === 'Tab' && acItems.length) { e.preventDefault(); acceptSuggestion(acIndex >= 0 ? acIndex : 0); }
    else if (e.key === 'Escape') { closeSuggestions(); }
});
acList.addEventListener('mousedown', (e) => {
    const li = e.target.closest('li');
    if (li) { e.preventDefault(); acceptSuggestion(Number(li.dataset.i)); }
});
searchInput.addEventListener('blur', () => setTimeout(closeSuggestions, 100));

// ---------------------------------------------------------------- Date range

// Calendar buttons open a hidden native <input type=date> and copy its value into the text field.
document.querySelectorAll('.picker-btn').forEach((btn) => {
    const text = $(btn.dataset.picker);
    const native = document.querySelector(`.native-picker[data-for="${btn.dataset.picker}"]`);
    btn.addEventListener('click', () => {
        if (DATE_RE.test(text.value.trim())) native.value = text.value.trim();
        if (native.showPicker) native.showPicker(); else native.click();
    });
    native.addEventListener('change', () => { text.value = native.value; text.classList.remove('invalid'); });
});

$('dateForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const status = $('dateStatus');
    const list = $('dateResults');
    const startEl = $('startDate');
    const endEl = $('endDate');
    const start = startEl.value.trim();
    const end = endEl.value.trim();
    list.innerHTML = '';

    const bad = [startEl, endEl].filter((el) => !DATE_RE.test(el.value.trim()));
    markInvalid([startEl, endEl], bad);
    if (bad.length) return showError(status, DATE_MSG);

    loading(status, 'Finding articles…');
    await busy(e.target, async () => {
        try {
            const data = await api('/search/date-range', { startDate: start, endDate: end });
            if (data.count === 0) {
                setStatus(status, 'empty', `No articles found between ${escapeHtml(start)} and ${escapeHtml(end)}.`);
            } else {
                setStatus(status, '', `${data.count} article${data.count === 1 ? '' : 's'} from ${escapeHtml(formatDate(start))} to ${escapeHtml(formatDate(end))}, oldest first`);
                renderArticles(list, data.results);
            }
        } catch (err) {
            if (err.status === 400) markInvalid([startEl, endEl], [startEl, endEl]);
            showError(status, err.message);
        }
    });
});

// ---------------------------------------------------------------- Top topics

$('topicsForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const status = $('topicsStatus');
    const out = $('topicsResults');
    const periodEl = $('topicsPeriod');
    const nEl = $('topicsN');
    const period = periodEl.value.trim();
    const n = nEl.value.trim() || '10';
    out.innerHTML = '';

    if (!PERIOD_RE.test(period)) {
        markInvalid([periodEl, nEl], [periodEl]);
        return showError(status, PERIOD_MSG);
    }
    markInvalid([periodEl, nEl], []);

    loading(status, 'Analyzing topics…');
    await busy(e.target, async () => {
        try {
            const data = await api('/topics/top', { period, n });
            if (!data.topics.length) {
                setStatus(status, 'empty', `No articles were published in ${escapeHtml(period)}.`);
                return;
            }
            setStatus(status, '', `Top ${data.topics.length} topic${data.topics.length === 1 ? '' : 's'} for <strong>${escapeHtml(period)}</strong>`);
            const max = data.topics[0].mentionCount || 1;
            out.innerHTML = `
                <table class="table">
                    <thead><tr><th>#</th><th>Word</th><th class="bar-cell"></th><th>Mentions</th></tr></thead>
                    <tbody>${data.topics.map((t, i) => `
                        <tr>
                            <td class="num">${i + 1}</td>
                            <td>${escapeHtml(t.topicName)}</td>
                            <td class="bar-cell"><div class="bar" style="width:${(t.mentionCount / max) * 100}%"></div></td>
                            <td class="num">${t.mentionCount.toLocaleString()}</td>
                        </tr>`).join('')}
                    </tbody>
                </table>`;
        } catch (err) {
            if (err.status === 400) markInvalid([periodEl, nEl], /N must/.test(err.message) ? [nEl] : [periodEl]);
            showError(status, err.message);
        }
    });
});

// ---------------------------------------------------------------- Topic trend

$('trendForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const status = $('trendStatus');
    const out = $('trendResults');
    const topicEl = $('trendTopic');
    const startEl = $('trendStart');
    const endEl = $('trendEnd');
    const topic = topicEl.value.trim();
    out.innerHTML = '';

    if (!topic || /\s/.test(topic)) {
        markInvalid([topicEl, startEl, endEl], [topicEl]);
        return showError(status, 'Error: Please enter a single topic word.');
    }
    const bad = [startEl, endEl].filter((el) => !PERIOD_RE.test(el.value.trim()));
    markInvalid([topicEl, startEl, endEl], bad);
    if (bad.length) return showError(status, PERIOD_MSG);

    loading(status, 'Computing trend…');
    await busy(e.target, async () => {
        try {
            const data = await api(`/topics/${encodeURIComponent(topic)}/trends`,
                { startPeriod: startEl.value.trim(), endPeriod: endEl.value.trim() });
            setStatus(status, '', `<strong>${escapeHtml(data.topic)}</strong>: ${data.total.toLocaleString()} mention${data.total === 1 ? '' : 's'} across ${data.trend.length} month${data.trend.length === 1 ? '' : 's'}`);
            const max = Math.max(1, ...data.trend.map((p) => p.count));
            out.innerHTML = `
                <table class="table">
                    <thead><tr><th>Month</th><th class="bar-cell"></th><th>Count</th></tr></thead>
                    <tbody>${data.trend.map((p) => `
                        <tr>
                            <td>${escapeHtml(p.period)}</td>
                            <td class="bar-cell"><div class="bar ${p.count ? '' : 'zero'}" style="width:${(p.count / max) * 100}%"></div></td>
                            <td class="num">${p.count.toLocaleString()}</td>
                        </tr>`).join('')}
                    </tbody>
                </table>`;
        } catch (err) {
            if (err.status === 400) markInvalid([topicEl, startEl, endEl], [startEl, endEl]);
            showError(status, err.message);
        }
    });
});

// ---------------------------------------------------------------- Stats

async function loadStats() {
    const status = $('statsStatus');
    const out = $('statsResults');
    loading(status, 'Loading statistics…');
    try {
        const s = await api('/stats');
        setStatus(status, '', '');
        out.innerHTML = [
            ['Total articles', s.totalArticles.toLocaleString()],
            ['Earliest article', formatDate(s.earliestDate)],
            ['Latest article', formatDate(s.latestDate)],
        ].map(([label, value]) => `
            <div class="card stat"><div class="stat-label">${label}</div><div class="stat-value">${escapeHtml(value)}</div></div>`).join('');
    } catch (err) {
        out.innerHTML = '';
        showError(status, err.message);
    }
}
$('statsRefresh').addEventListener('click', loadStats);

// ---------------------------------------------------------------- Article details

const modal = $('articleModal');
const modalBody = $('modalBody');

async function openArticle(id) {
    modalBody.innerHTML = '<div class="status"><span class="spinner"></span>Loading article…</div>';
    if (!modal.open) modal.showModal();
    try {
        const a = await api(`/articles/${encodeURIComponent(id)}`);
        modalBody.innerHTML = `
            <h3 id="modalTitle">${escapeHtml(a.title)}</h3>
            <dl class="detail-meta">
                <dt>Published</dt><dd>${escapeHtml(formatDate(a.date))} (${escapeHtml(a.date ?? '—')})</dd>
                <dt>Source</dt><dd>${escapeHtml(sourceName(a.source) || '—')}</dd>
                <dt>Article ID</dt><dd>${escapeHtml(a.id)}</dd>
                <dt>URL</dt><dd>${a.url ? `<a href="${escapeHtml(a.url)}" target="_blank" rel="noopener noreferrer">${escapeHtml(a.url)}</a>` : '—'}</dd>
            </dl>
            <div class="detail-body">${escapeHtml(a.body)}</div>`;
    } catch (err) {
        modalBody.innerHTML = `<div class="status error">${escapeHtml(err.message)}</div>`;
    }
}
$('modalClose').addEventListener('click', () => modal.close());
modal.addEventListener('click', (e) => { if (e.target === modal) modal.close(); });

// ---------------------------------------------------------------- Init

loadHeader();
const initial = location.hash.slice(1);
if (tabs.some((t) => t.dataset.panel === initial)) showPanel(initial, false);
