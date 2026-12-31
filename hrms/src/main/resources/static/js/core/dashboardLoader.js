/**
 * Loader Dashboard per role dengan pola zero-layout-shift skeleton & lazy loading per widget:
 * 1. Render skeleton kartu widget secara instan (tanpa teks loading sementara yang menggeser layout).
 * 2. Fetch manifest ringan dari GET /api/v1/dashboard?companyId=...
 * 3. Widget priority HIGH -> fetch paralel ke GET /api/v1/dashboard/widgets/{widgetKey}?companyId=...
 * 4. Widget priority LAZY -> fetch saat mendekati viewport via IntersectionObserver.
 * 5. AbortController membatalkan request berjalan saat pindah menu / ganti perusahaan.
 * 6. Isolasi error & tombol "Coba Lagi" per widget (kegagalan 1 widget tidak menjatuhkan dashboard).
 */

import { apiFetch, clearButtonBusy, setButtonBusy, showToast } from './ui.js';
import { applyBadge, formatInteger } from './format.js';

let activeDashboardController = null;
let activeObserver = null;

/**
 * Membatalkan seluruh request widget & manifest yang masih berjalan serta memutus
 * IntersectionObserver aktif (dipanggil saat user ganti perusahaan atau pindah menu).
 */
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

// Batalkan request tertunda agar data dari company/menu sebelumnya tidak menimpa tampilan baru.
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
            empty.textContent = data?.emptyMessage || 'Belum ada item yang memerlukan perhatian.';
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

            main.appendChild(title);
            if (item.subtitle || item.description) {
                const sub = document.createElement('span');
                sub.className = 'highlight-subtitle';
                sub.textContent = item.subtitle || item.description;
                main.appendChild(sub);
            }
            li.appendChild(main);

            if (item.status || item.badge) {
                const badge = document.createElement('span');
                const badgeText = item.status || item.badge;
                badge.textContent = badgeText;
                applyBadge(badge, item.variant || badgeText);
                li.appendChild(badge);
            }

            const targetMenu = item.menuId || widgetMeta.menuId;
            if (targetMenu) {
                li.classList.add('is-interactive');
                li.tabIndex = 0;
                li.setAttribute('role', 'button');
                li.addEventListener('click', () => navigateToMenu(targetMenu));
                li.addEventListener('keydown', (e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        navigateToMenu(targetMenu);
                    }
                });
            }
            ul.appendChild(li);
        }
        bodyEl.appendChild(ul);
        return;
    }

    // Default: KPI metric widget (26px tabular-nums)
    const topBlock = document.createElement('div');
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
    topBlock.appendChild(valRow);

    if (data?.subtext || data?.unit || data?.description) {
        const sub = document.createElement('p');
        sub.className = 'kpi-subtext';
        sub.textContent = data.subtext || data.unit || data.description;
        topBlock.appendChild(sub);
    }
    bodyEl.appendChild(topBlock);

    const targetMenu = data?.menuId || widgetMeta.menuId;
    if (targetMenu) {
        const actWrap = document.createElement('div');
        actWrap.className = 'widget-action-row';
        const link = document.createElement('button');
        link.type = 'button';
        link.className = 'btn btn-outline btn-sm';
        link.textContent = 'Lihat Detail';
        link.addEventListener('click', () => navigateToMenu(targetMenu));
        actWrap.appendChild(link);
        bodyEl.appendChild(actWrap);
    }
}

/**
 * Memuat dashboard berbasis role dengan skeleton-first tanpa layout shift dan lazy loading per widget.
 *
 * @param {HTMLElement} containerEl Kontainer utama <main>.
 * @param {Document} tplDoc Dokumen HTML template milik dashboard role terkait.
 * @param {object} uiContext Konteks sesi (activeCompanyId, allowedCompanies, roles, enabledModules).
 * @param {{ roleLabel: string, defaultWidgets?: Array<object>, quickLinks?: Array<object> }} config Konfigurasi fallback per role.
 */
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
        subtitleEl.classList.add('menu-subtitle');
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

    function createWidgetSkeletonCard(widget) {
        const key = widget.key || widget.widgetKey || '';
        const card = document.createElement('article');
        card.className = 'widget-card';
        if (widget.wide || widget.type === 'list') {
            card.classList.add('is-wide');
        }
        if (key) {
            card.dataset.widgetKey = key;
        }

        const header = document.createElement('div');
        header.className = 'widget-header';
        const title = document.createElement('h2');
        title.className = 'widget-title';
        title.textContent = widget.title || widget.label || key;
        header.appendChild(title);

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
        return { card, skeletonEl, bodySlotEl, errorSlotEl, errorTextEl, retryWidgetBtn };
    }

    function mountWidgetSkeletons(widgets, shouldFetch = true) {
        widgetGridEl.replaceChildren();
        const highWidgets = [];
        const lazyWidgets = [];

        for (const widget of widgets) {
            const key = widget.key || widget.widgetKey;
            if (!key) {
                continue;
            }
            const cardState = createWidgetSkeletonCard(widget);
            widgetGridEl.appendChild(cardState.card);

            if (!shouldFetch) {
                continue;
            }

            cardState.retryWidgetBtn.addEventListener('click', async () => {
                setButtonBusy(cardState.retryWidgetBtn, 'Memuat...');
                await fetchAndRenderWidget(widget, cardState);
                clearButtonBusy(cardState.retryWidgetBtn);
            });

            const isLazy = String(widget.priority || 'HIGH').toUpperCase() === 'LAZY';
            if (isLazy) {
                lazyWidgets.push({ widget, cardState });
            } else {
                highWidgets.push({ widget, cardState });
            }
        }

        if (!shouldFetch) {
            return;
        }

        if (highWidgets.length > 0) {
            Promise.allSettled(
                highWidgets.map(({ widget, cardState }) => fetchAndRenderWidget(widget, cardState))
            );
        }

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
        // Zero layout shift: langsung tampilkan struktur kartu skeleton seukuran widget asli sejak frame pertama.
        if (loadingEl) {
            loadingEl.hidden = true;
        }
        errorEl.hidden = true;
        bodyEl.hidden = false;
        renderQuickLinks(config.quickLinks || []);
        mountWidgetSkeletons(config.defaultWidgets || [], false);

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
            const defaultMetaMap = new Map((config.defaultWidgets || []).map((w) => [w.key, w]));
            const widgets = Array.isArray(manifest?.widgets) && manifest.widgets.length > 0
                ? manifest.widgets.map((w) => {
                    const fallback = defaultMetaMap.get(w.widgetKey || w.key) || {};
                    return { ...fallback, ...w, key: w.widgetKey || w.key };
                })
                : (config.defaultWidgets || []);

            renderQuickLinks(manifest?.quickLinks);
            mountWidgetSkeletons(widgets, true);
        } catch (err) {
            if (err?.name === 'AbortError' || signal.aborted) {
                return;
            }
            bodyEl.hidden = true;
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
