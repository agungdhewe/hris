/**
 * Helper rendering template HTML modular (<template data-tpl="...">) secara aman untuk ESS.
 * Menggunakan textContent untuk mencegah XSS; dilarang memakai innerHTML untuk data API.
 */

export function renderTemplate(templateEl, data = {}) {
    const fragment = templateEl.content.cloneNode(true);
    for (const [key, value] of Object.entries(data)) {
        const target = fragment.querySelector(`[data-field="${key}"]`);
        if (target) {
            target.textContent = value ?? '';
        }
    }
    return fragment;
}

export function renderList(containerEl, templateEl, items = [], mapFn = (item) => item) {
    containerEl.replaceChildren();
    const batch = document.createDocumentFragment();
    for (const item of items) {
        batch.appendChild(renderTemplate(templateEl, mapFn(item)));
    }
    containerEl.appendChild(batch);
}

export function fillForm(formEl, data = {}) {
    for (const [key, value] of Object.entries(data)) {
        const input = formEl.elements.namedItem(key);
        if (input && 'value' in input) {
            input.value = value ?? '';
        }
    }
}
