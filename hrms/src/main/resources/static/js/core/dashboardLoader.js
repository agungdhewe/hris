/**
 * Loader Dashboard per role dengan lazy loading per widget:
 * 1. Fetch manifest ringan dari GET /api/v1/dashboard?companyId=...
 * 2. Render skeleton placeholder untuk semua widget sejak awal
 * 3. Widget priority HIGH -> fetch paralel ke GET /api/v1/dashboard/widgets/{widgetKey}?companyId=...
 * 4. Widget priority LAZY -> fetch saat masuk viewport via IntersectionObserver
 * 5. AbortController membatalkan request berjalan saat pindah menu / ganti company
 * 6. Isolasi error & retry per widget (kegagalan 1 widget tidak menjatuhkan halaman)
 */

import { apiFetch, clearButtonBusy, setButtonBusy, showToast } from './ui.js';
import { applyBadge, formatInteger } from './format.js';

let activeDashboardController = null;
let activeObserver = null;

export function abortActiveDashboardLoads() {
    if (activeObserver) {
        activeObserver.disconnect();
        activeObserver = null;
    }
    if (activeDashboardController) {
        activeDashboardController.abort();
        activeDashboardController = null;
    }
}

window.addEventListener('hris:company-changed', abortActiveDashboardLoads);
window.addEventListener('hris:navigate-menu', abortActiveDashboardLoads);

function navigateToMenu(menuId) {
    if (!menuId) {
        return;
    }
    window.dispatchEvent(new CustomEvent('hris:navigate-menu', { detail: { menuId } }));
}

function formatMetricValue(val) {
    if (typeof val === 'number') {
        return formatInteger(val);
    }
    return val !== undefined && val !== null ? String(val) : '-';
}

function createSkeletonElement() {
    const wrap = document.createElement('div');
    wrap.className = 'widget-skeleton';
    wrap.setAttribute('aria-hidden', 'true');

    const lg = document.createElement('div');
    lg.className = 'skeleton-block skeleton-line-lg';
    const md = document.createElement('div');
    md.className = 'skeleton-block skeleton-line-md';
    const sm = document.createElement('div');
    sm.className = 'skeleton-block skeleton-line-sm';

    wrap.append(lg, md, sm);
    return wrap;
}

function renderWidgetData(bodyEl, widgetMeta, payload) {
    bodyEl.replaceChildren();
    const data = payload?.data && typeof payload.data === 'object' ? payload.data : payload;
    const items = Array.isArray(data?.items) ? data.items
        : (Array.isArray(data?.highlights) ? data.highlights : null);

    if (items) {
        if (items.length === 0) {
            const empty = document.createElement('p');
            empty.className = 'text-muted';
            empty.textContent = data?.emptyMessage || 'Belum ada data untuk ditampilkan.';
            bodyEl.appendChild(empty);
            return;
        }
        const ul = document.createElement('ul');
        ul.className = 'highlight-list';
        for (const item of items) {
            const li = document.createElement('li');
            li.className = 'highlight-item';

            const main = document.createElement('div');
            main.className = 'highlight-main';

            const title = document.createElement('span');
            title.className = 'highlight-title';
            title.textContent = item.title || item.label || '-';

            const sub = document.createElement('span');
            sub.className = 'highlight-subtitle';
            sub.textContent = item.subtitle || item.description || '';

            main.append(title, sub);
            li.appendChild(main);

            if (item.status || item.badge) {
                const badge = document.createElement('span');
                const badgeText = item.status || item.badge;
                badge.textContent = badgeText;
                applyBadge(badge, item.variant || badgeText);
                li.appendChild(badge);
            }

            if (item.menuId || widgetMeta.menuId) {
                const targetMenu = item.menuId || widgetMeta.menuId;
                li.classList.add('grid-view-link');
                li.addEventListener('click', () => navigateToMenu(targetMenu));
            }
            ul.appendChild(li);
        }
        bodyEl.appendChild(ul);
        return;
    }

    // Default: KPI metric widget
    const valRow = document.createElement('div');
    valRow.className = 'kpi-value-row';

    const valEl = document.createElement('span');
    valEl.className = 'kpi-value';
    valEl.textContent = data?.formattedValue !== undefined && data?.formattedValue !== null
        ? String(data.formattedValue)
        : formatMetricValue(data?.value);
    valRow.appendChild(valEl);

    if (data?.badge || data?.status) {
        const badge = document.createElement('span');
        const badgeText = data.badge || data.status;
        badge.textContent = badgeText;
        applyBadge(badge, data.variant || badgeText);
        valRow.appendChild(badge);
    }
    bodyEl.appendChild(valRow);

    if (data?.subtext || data?.unit || data?.description) {
        const sub = document.createElement('span');
        sub.className = 'kpi-subtext';
        sub.textContent = data.subtext || data.unit || data.description;
        bodyEl.appendChild(sub);
    }

    const targetMenu = data?.menuId || widgetMeta.menuId;
    if (targetMenu) {
        const link = document.createElement('button');
        link.type = 'button';
        link.className = 'btn btn-outline btn-sm';
        link.textContent = 'Buka Menu';
        link.addEventListener('click', () => navigateToMenu(targetMenu));
        bodyEl.appendChild(link);
    }
}

export async function mountLazyDashboard(containerEl, tplDoc, uiContext, config) {
    abortActiveDashboardLoads();
    const controller = new AbortController();
    activeDashboardController = controller;
    const { signal } = controller;

    const pageTpl = tplDoc.querySelector('template[data-tpl="page"]');
    const quickLinkTpl = tplDoc.querySelector('template[data-tpl="quick-link"]');
    containerEl.replaceChildren(pageTpl.content.cloneNode(true));

    const subtitleEl = containerEl.querySelector('[data-slot="dashboard-subtitle"]');
    const loadingEl = containerEl.querySelector('[data-slot="loading-state"]');
    const errorEl = containerEl.querySelector('[data-slot="error-state"]');
    const errorMsgEl = containerEl.querySelector('[data-slot="error-message"]');
    const bodyEl = containerEl.querySelector('[data-slot="dashboard-body"]');
    const widgetGridEl = containerEl.querySelector('[data-slot="widget-grid"]');
    const quickLinksGridEl = containerEl.querySelector('[data-slot="quicklinks-grid"]');
    const refreshBtn = containerEl.querySelector('[data-action="refresh"]');
    const retryBtn = containerEl.querySelector('[data-action="retry"]');

    const companies = Array.isArray(uiContext?.allowedCompanies) ? uiContext.allowedCompanies : [];
    const activeCompany = companies.find((c) => c.id === uiContext?.activeCompanyId) || companies[0];
    if (subtitleEl) {
        subtitleEl.textContent = [activeCompany?.name, config.roleLabel].filter(Boolean).join(' · ');
    }

    function renderQuickLinks(apiLinks = []) {
        if (!quickLinksGridEl || !quickLinkTpl) {
            return;
        }
        const links = Array.isArray(apiLinks) && apiLinks.length > 0 ? apiLinks : (config.quickLinks || []);
        quickLinksGridEl.replaceChildren();
        for (const link of links) {
            const frag = quickLinkTpl.content.cloneNode(true);
            const btn = frag.querySelector('.quick-link-btn');
            frag.querySelector('[data-field="label"]').textContent = link.label || link.title || '-';
            frag.querySelector('[data-field="description"]').textContent = link.description || '';
            btn.addEventListener('click', () => navigateToMenu(link.menuId));
            quickLinksGridEl.appendChild(frag);
        }
    }

    async function fetchAndRenderWidget(widgetMeta, cardState) {
        const { skeletonEl, bodySlotEl, errorSlotEl, errorTextEl, retryWidgetBtn } = cardState;
        skeletonEl.hidden = false;
        bodySlotEl.hidden = true;
        errorSlotEl.hidden = true;

        const key = encodeURIComponent(widgetMeta.key || widgetMeta.widgetKey);
        const query = uiContext?.activeCompanyId ? `?companyId=${uiContext.activeCompanyId}` : '';

        try {
            const resp = await apiFetch(`/api/v1/dashboard/widgets/${key}${query}`, { signal });
            if (!resp.ok) {
                const errData = await resp.json().catch(() => ({}));
                throw new Error(errData.message || `Gagal memuat widget (HTTP ${resp.status}).`);
            }
            const payload = await resp.json();
            if (signal.aborted) {
                return;
            }
            renderWidgetData(bodySlotEl, widgetMeta, payload);
            skeletonEl.hidden = true;
            bodySlotEl.hidden = false;
        } catch (err) {
            if (err?.name === 'AbortError' || signal.aborted) {
                return;
            }
            skeletonEl.hidden = true;
            errorTextEl.textContent = err?.message || 'Gagal memuat data widget.';
            errorSlotEl.hidden = false;
            clearButtonBusy(retryWidgetBtn);
        }
    }

    function mountWidgetSkeletons(widgets) {
        widgetGridEl.replaceChildren();
        const highWidgets = [];
        const lazyWidgets = [];

        for (const widget of widgets) {
            const key = widget.key || widget.widgetKey;
            if (!key) {
                continue;
            }

            const card = document.createElement('article');
            card.className = 'widget-card';
            if (widget.wide || widget.type === 'list') {
                card.classList.add('is-wide');
            }
            card.dataset.widgetKey = key;

            const header = document.createElement('div');
            header.className = 'widget-header';
            const title = document.createElement('h2');
            title.className = 'widget-title';
            title.textContent = widget.title || widget.label || key;
            header.appendChild(title);

            if (widget.priority) {
                const prioBadge = document.createElement('span');
                prioBadge.className = 'badge badge-neutral';
                prioBadge.textContent = String(widget.priority).toUpperCase();
                header.appendChild(prioBadge);
            }

            const skeletonEl = createSkeletonElement();
            const bodySlotEl = document.createElement('div');
            bodySlotEl.className = 'widget-body';
            bodySlotEl.hidden = true;

            const errorSlotEl = document.createElement('div');
            errorSlotEl.className = 'widget-error';
            errorSlotEl.hidden = true;

            const errorTextEl = document.createElement('span');
            errorTextEl.textContent = 'Gagal memuat widget.';

            const retryWidgetBtn = document.createElement('button');
            retryWidgetBtn.type = 'button';
            retryWidgetBtn.className = 'btn btn-outline btn-sm';
            retryWidgetBtn.textContent = 'Coba Lagi';

            errorSlotEl.append(errorTextEl, retryWidgetBtn);
            card.append(header, skeletonEl, bodySlotEl, errorSlotEl);
            widgetGridEl.appendChild(card);

            const cardState = { card, skeletonEl, bodySlotEl, errorSlotEl, errorTextEl, retryWidgetBtn };
            retryWidgetBtn.addEventListener('click', async () => {
                setButtonBusy(retryWidgetBtn, 'Memuat...');
                await fetchAndRenderWidget(widget, cardState);
                clearButtonBusy(retryWidgetBtn);
            });

            const isLazy = String(widget.priority || 'HIGH').toUpperCase() === 'LAZY';
            if (isLazy) {
                lazyWidgets.push({ widget, cardState });
            } else {
                highWidgets.push({ widget, cardState });
            }
        }

        // HIGH priority widgets: fetch paralel
        if (highWidgets.length > 0) {
            Promise.allSettled(
                highWidgets.map(({ widget, cardState }) => fetchAndRenderWidget(widget, cardState))
            );
        }

        // LAZY priority widgets: IntersectionObserver
        if (lazyWidgets.length > 0) {
            if ('IntersectionObserver' in window) {
                const stateMap = new Map();
                const observer = new IntersectionObserver((entries) => {
                    for (const entry of entries) {
                        if (!entry.isIntersecting) {
                            continue;
                        }
                        const item = stateMap.get(entry.target);
                        if (item) {
                            observer.unobserve(entry.target);
                            stateMap.delete(entry.target);
                            fetchAndRenderWidget(item.widget, item.cardState);
                        }
                    }
                }, { rootMargin: '80px 0px', threshold: 0.01 });

                activeObserver = observer;
                for (const item of lazyWidgets) {
                    stateMap.set(item.cardState.card, item);
                    observer.observe(item.cardState.card);
                }
            } else {
                for (const { widget, cardState } of lazyWidgets) {
                    fetchAndRenderWidget(widget, cardState);
                }
            }
        }
    }

    async function loadManifest() {
        loadingEl.hidden = false;
        errorEl.hidden = true;
        bodyEl.hidden = true;

        const query = uiContext?.activeCompanyId ? `?companyId=${uiContext.activeCompanyId}` : '';
        try {
            const resp = await apiFetch(`/api/v1/dashboard${query}`, { signal });
            if (!resp.ok) {
                const errData = await resp.json().catch(() => ({}));
                throw new Error(errData.message || `Gagal memuat manifest dashboard (HTTP ${resp.status}).`);
            }
            const manifest = await resp.json();
            if (signal.aborted) {
                return;
            }
            const widgets = Array.isArray(manifest?.widgets) && manifest.widgets.length > 0
                ? manifest.widgets
                : (config.defaultWidgets || []);

            renderQuickLinks(manifest?.quickLinks);
            loadingEl.hidden = true;
            bodyEl.hidden = false;
            mountWidgetSkeletons(widgets);
        } catch (err) {
            if (err?.name === 'AbortError' || signal.aborted) {
                return;
            }
            loadingEl.hidden = true;
            if (errorMsgEl) {
                errorMsgEl.textContent = err?.message || 'Terjadi gangguan koneksi saat memuat dashboard.';
            }
            errorEl.hidden = false;
            showToast('Gagal memuat manifest dashboard.', 'danger');
        }
    }

    if (refreshBtn) {
        refreshBtn.addEventListener('click', async () => {
            setButtonBusy(refreshBtn, 'Memuat...');
            try {
                await mountLazyDashboard(containerEl, tplDoc, uiContext, config);
            } finally {
                clearButtonBusy(refreshBtn);
            }
        });
    }

    if (retryBtn) {
        retryBtn.addEventListener('click', async () => {
            setButtonBusy(retryBtn, 'Memuat...');
            try {
                await loadManifest();
            } finally {
                clearButtonBusy(retryBtn);
            }
        });
    }

    await loadManifest();
}
