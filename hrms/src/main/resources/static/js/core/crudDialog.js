/**
 * Pengelola terpusat lifecycle Dialog View <-> Dialog Edit/Create untuk seluruh menu CRUD HRMS:
 * - Satu backdrop persisten (transisi View <-> Edit mulus tanpa kedipan backdrop).
 * - Ukuran proporsional & seragam di desktop (draggable, resizable, tombol Maximize/Restore) dan full-screen di mobile (< 768px).
 * - Validasi inline terintegrasi (validateFormInline + pemetaan field_errors[] API + fokus ke field error pertama).
 * - Dirty form guard terpusat:
 *   - Backdrop click saat dirty diabaikan (tidak menutup dialog).
 *   - Batal / Esc pada mode Edit kembali ke Dialog View; pada mode Create langsung ke grid.
 *   - Klik silang (×) langsung menutup dialog ke grid.
 *   - Simpan berhasil: refresh grid terlebih dahulu, baru tutup dialog.
 *   - Simpan gagal: dialog tetap terbuka dan menampilkan error tanpa menghilangkan input pengguna.
 */

import {
    clearButtonBusy, closeTopModal, confirmAction, pushModal,
    setButtonBusy, setFieldError, validateFormInline
} from './ui.js';

const SVG_NS = 'http://www.w3.org/2000/svg';

function setButtonIconLabel(btn, iconClass, labelText) {
    const icon = document.createElement('i');
    icon.className = `bi ${iconClass}`;
    icon.setAttribute('aria-hidden', 'true');
    const span = document.createElement('span');
    span.textContent = labelText;
    btn.replaceChildren(icon, span);
}

function createMaximizeIcon(isMaximized) {
    const svg = document.createElementNS(SVG_NS, 'svg');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('width', '16');
    svg.setAttribute('height', '16');
    svg.setAttribute('fill', 'none');
    svg.setAttribute('stroke', 'currentColor');
    svg.setAttribute('stroke-width', '2');
    svg.setAttribute('stroke-linecap', 'round');
    svg.setAttribute('stroke-linejoin', 'round');
    svg.setAttribute('aria-hidden', 'true');

    const paths = isMaximized
        ? ['M4 14h6v6', 'M20 10h-6V4', 'M14 10l7-7', 'M3 21l7-7']
        : ['M15 3h6v6', 'M9 21H3v-6', 'M21 3l-7 7', 'M3 21l7-7'];

    for (const d of paths) {
        const p = document.createElementNS(SVG_NS, 'path');
        p.setAttribute('d', d);
        svg.appendChild(p);
    }
    return svg;
}

function enableDesktopDrag(headerEl, dialogEl) {
    let startX = 0;
    let startY = 0;
    let offsetX = 0;
    let offsetY = 0;
    let dragging = false;

    headerEl.addEventListener('mousedown', (e) => {
        if (window.innerWidth < 768 || dialogEl.classList.contains('is-maximized')) {
            return;
        }
        if (e.target instanceof Element && e.target.closest('button')) {
            return;
        }
        dragging = true;
        startX = e.clientX - offsetX;
        startY = e.clientY - offsetY;
    });

    const onMove = (e) => {
        if (!dragging) {
            return;
        }
        offsetX = e.clientX - startX;
        offsetY = e.clientY - startY;
        dialogEl.style.transform = `translate3d(${offsetX}px, ${offsetY}px, 0)`;
    };

    const onUp = () => {
        dragging = false;
    };

    document.addEventListener('mousemove', onMove);
    document.addEventListener('mouseup', onUp);

    return () => {
        document.removeEventListener('mousemove', onMove);
        document.removeEventListener('mouseup', onUp);
    };
}

/**
 * Membuka alur Dialog View dan/atau Dialog Edit/Create dengan satu backdrop persisten.
 *
 * @param {object} config Konfigurasi alur CRUD dialog.
 * @param {(ctx: { switchToEdit: () => Promise<void>, closeToGrid: () => void, reloadView: () => Promise<void> }) => Promise<object>} [config.buildView] Builder mode View.
 * @param {(ctx: { fromView: boolean, switchToView: () => Promise<void>, closeToGrid: () => void }) => Promise<object>|object} [config.buildEdit] Builder mode Edit/Create.
 * @param {() => Promise<void>} [config.onRefreshGrid] Callback refresh grid sebelum dialog ditutup.
 * @param {'view'|'create'} [config.initialMode='view'] Mode awal saat dialog dibuka.
 * @param {'default'|'wide'} [config.size='default'] Ukuran dialog desktop ('default' 860px atau 'wide' 1140px).
 */
export async function openCrudFlow({
    buildView,
    buildEdit,
    onRefreshGrid,
    initialMode = 'view',
    size = 'default'
}) {
    const backdrop = document.createElement('div');
    backdrop.className = 'modal-backdrop is-crud-backdrop';

    const dialog = document.createElement('div');
    dialog.className = `modal-dialog modal-dialog-crud${size === 'wide' ? ' is-wide' : ''}`;
    dialog.setAttribute('role', 'dialog');
    dialog.setAttribute('aria-modal', 'true');
    backdrop.appendChild(dialog);

    let isMaximized = false;
    let currentMode = initialMode;
    let isDirtyFlag = false;
    let forceClosing = false;
    let activeSaveBtn = null;
    let activeOnSave = null;
    let cleanupDrag = null;

    const closeToGrid = () => {
        forceClosing = true;
        isDirtyFlag = false;
        if (cleanupDrag) {
            cleanupDrag();
            cleanupDrag = null;
        }
        closeTopModal();
    };

    const confirmDiscardIfDirty = async () => {
        if (!isDirtyFlag) {
            return true;
        }
        return confirmAction({
            title: 'Buang perubahan?',
            message: 'Perubahan yang belum disimpan akan hilang.',
            confirmText: 'Buang',
            variant: 'danger'
        });
    };

    function buildHeader(titleText, subtitleText, onCloseX) {
        const header = document.createElement('div');
        header.className = 'modal-header';

        const titleWrap = document.createElement('div');
        const h2 = document.createElement('h2');
        const headingId = `crud-dialog-title-${Date.now()}`;
        h2.id = headingId;
        h2.textContent = titleText || '';
        dialog.setAttribute('aria-labelledby', headingId);
        titleWrap.appendChild(h2);

        if (subtitleText) {
            const sub = document.createElement('p');
            sub.className = 'text-muted text-mono';
            sub.textContent = subtitleText;
            titleWrap.appendChild(sub);
        }

        const actions = document.createElement('div');
        actions.className = 'modal-header-actions';

        const maxBtn = document.createElement('button');
        maxBtn.type = 'button';
        maxBtn.className = 'modal-close modal-maximize-btn';
        const updateMaxBtn = () => {
            maxBtn.setAttribute('aria-label', isMaximized ? 'Pulihkan ukuran dialog' : 'Perbesar layar penuh');
            maxBtn.setAttribute('title', isMaximized ? 'Pulihkan' : 'Layar penuh');
            maxBtn.replaceChildren(createMaximizeIcon(isMaximized));
        };
        updateMaxBtn();
        maxBtn.addEventListener('click', () => {
            isMaximized = !isMaximized;
            dialog.classList.toggle('is-maximized', isMaximized);
            updateMaxBtn();
        });

        const closeBtn = document.createElement('button');
        closeBtn.type = 'button';
        closeBtn.className = 'modal-close';
        closeBtn.setAttribute('aria-label', 'Tutup dialog');
        closeBtn.textContent = '×';
        closeBtn.addEventListener('click', onCloseX);

        actions.append(maxBtn, closeBtn);
        header.append(titleWrap, actions);

        if (cleanupDrag) {
            cleanupDrag();
        }
        cleanupDrag = enableDesktopDrag(header, dialog);
        return header;
    }

    function triggerSwapAnimation() {
        dialog.classList.remove('modal-dialog-transition');
        // Memicu reflow ringan agar animasi CSS transisi View <-> Edit berjalan ulang tanpa kedipan backdrop.
        void dialog.offsetWidth;
        dialog.classList.add('modal-dialog-transition');
    }

    async function renderViewMode() {
        currentMode = 'view';
        isDirtyFlag = false;
        activeSaveBtn = null;
        activeOnSave = null;

        const viewData = await buildView({
            switchToEdit: () => renderEditMode(true),
            reloadView: () => renderViewMode(),
            closeToGrid
        });

        dialog.replaceChildren();
        dialog.appendChild(buildHeader(viewData.title, viewData.subtitle, closeToGrid));

        const body = document.createElement('div');
        body.className = 'modal-body';
        if (viewData.bodyEl) {
            body.appendChild(viewData.bodyEl);
        }
        dialog.appendChild(body);

        const actions = Array.isArray(viewData.actions) ? viewData.actions : [];
        if (actions.length > 0) {
            const footer = document.createElement('div');
            footer.className = 'modal-footer modal-footer-center';
            const footerButtons = [];
            for (const act of actions) {
                const btn = document.createElement('button');
                btn.type = 'button';
                btn.className = act.className || 'btn btn-primary';
                btn.textContent = act.label;
                btn.addEventListener('click', () => act.onClick(btn, footerButtons));
                footerButtons.push(btn);
                footer.appendChild(btn);
            }
            dialog.appendChild(footer);
        }

        triggerSwapAnimation();
    }

    async function renderEditMode(fromView) {
        currentMode = fromView ? 'edit' : 'create';
        isDirtyFlag = false;

        const editData = await buildEdit({
            fromView,
            switchToView: () => renderViewMode(),
            closeToGrid
        });

        dialog.replaceChildren();
        const header = buildHeader(editData.title, editData.subtitle, async () => {
            if (await confirmDiscardIfDirty()) {
                closeToGrid();
            }
        });
        dialog.appendChild(header);

        const body = document.createElement('div');
        body.className = 'modal-body';

        const errorBanner = document.createElement('div');
        errorBanner.className = 'dialog-error-banner';
        errorBanner.setAttribute('role', 'alert');
        errorBanner.hidden = true;
        body.appendChild(errorBanner);

        const formEl = editData.formEl;
        formEl.setAttribute('novalidate', 'novalidate');
        formEl.addEventListener('input', () => { isDirtyFlag = true; });
        formEl.addEventListener('change', () => { isDirtyFlag = true; });
        body.appendChild(formEl);
        dialog.appendChild(body);

        const footer = document.createElement('div');
        footer.className = 'modal-footer modal-footer-split';

        const leftGroup = document.createElement('div');
        leftGroup.className = 'modal-footer-left';

        const dangerButtons = [];
        const cancelBtn = document.createElement('button');
        cancelBtn.type = 'button';
        cancelBtn.className = 'btn btn-secondary';
        setButtonIconLabel(cancelBtn, 'bi-x-lg', 'Batal');

        const saveBtn = document.createElement('button');
        saveBtn.type = 'button';
        saveBtn.className = 'btn btn-primary';
        setButtonIconLabel(saveBtn, 'bi-floppy', editData.saveLabel || 'Simpan');
        activeSaveBtn = saveBtn;

        if (fromView && editData.canDelete && typeof editData.onDelete === 'function') {
            const delLabel = editData.deleteLabel || 'Hapus';
            const delIcon = /nonaktif/i.test(delLabel) ? 'bi-slash-circle' : 'bi-trash3';
            const delBtn = document.createElement('button');
            delBtn.type = 'button';
            delBtn.className = 'btn btn-danger';
            setButtonIconLabel(delBtn, delIcon, delLabel);
            delBtn.addEventListener('click', async () => {
                setButtonBusy(delBtn, 'Memproses...', [cancelBtn, saveBtn, ...dangerButtons]);
                try {
                    const ok = await editData.onDelete();
                    if (ok) {
                        isDirtyFlag = false;
                        if (typeof onRefreshGrid === 'function') {
                            await onRefreshGrid();
                        }
                        closeToGrid();
                    }
                } finally {
                    clearButtonBusy(delBtn);
                }
            });
            dangerButtons.push(delBtn);
            leftGroup.appendChild(delBtn);
        }

        if (fromView && editData.canDeactivate && typeof editData.onDeactivate === 'function') {
            const deactBtn = document.createElement('button');
            deactBtn.type = 'button';
            deactBtn.className = 'btn btn-danger';
            setButtonIconLabel(deactBtn, 'bi-slash-circle', editData.deactivateLabel || 'Nonaktifkan');
            deactBtn.addEventListener('click', async () => {
                setButtonBusy(deactBtn, 'Menonaktifkan...', [cancelBtn, saveBtn, ...dangerButtons]);
                try {
                    const ok = await editData.onDeactivate();
                    if (ok) {
                        isDirtyFlag = false;
                        if (typeof onRefreshGrid === 'function') {
                            await onRefreshGrid();
                        }
                        closeToGrid();
                    }
                } finally {
                    clearButtonBusy(deactBtn);
                }
            });
            dangerButtons.push(deactBtn);
            leftGroup.appendChild(deactBtn);
        }

        if (leftGroup.childElementCount > 0) {
            footer.appendChild(leftGroup);
        }

        const rightGroup = document.createElement('div');
        rightGroup.className = 'modal-footer-group';

        cancelBtn.addEventListener('click', async () => {
            if (!(await confirmDiscardIfDirty())) {
                return;
            }
            if (fromView && typeof buildView === 'function') {
                await renderViewMode();
            } else {
                closeToGrid();
            }
        });

        const handleSave = async () => {
            errorBanner.hidden = true;
            if (!validateFormInline(formEl, editData.validate)) {
                return;
            }
            setButtonBusy(saveBtn, 'Menyimpan...', [cancelBtn, ...dangerButtons]);
            try {
                await editData.onSave(formEl);
                isDirtyFlag = false;
                if (typeof onRefreshGrid === 'function') {
                    await onRefreshGrid();
                }
                closeToGrid();
            } catch (err) {
                // Pemetaan field_errors[] dari kontrak ApiErrorResponse backend agar fokus langsung ke field terkait.
                const fieldErrors = Array.isArray(err?.fieldErrors) ? err.fieldErrors : [];
                let focusedField = null;
                for (const fe of fieldErrors) {
                    const ctrl = fe?.field ? formEl.elements.namedItem(fe.field) : null;
                    if (ctrl instanceof HTMLElement) {
                        setFieldError(ctrl, fe.message || 'Input tidak valid.');
                        if (!focusedField) {
                            focusedField = ctrl;
                        }
                    }
                }
                if (focusedField) {
                    focusedField.focus();
                }
                errorBanner.textContent = err?.message || 'Gagal menyimpan data.';
                errorBanner.hidden = false;
            } finally {
                clearButtonBusy(saveBtn);
            }
        };

        activeOnSave = handleSave;
        saveBtn.addEventListener('click', handleSave);
        formEl.addEventListener('submit', (e) => {
            e.preventDefault();
            handleSave();
        });

        rightGroup.append(cancelBtn, saveBtn);
        footer.appendChild(rightGroup);
        dialog.appendChild(footer);

        triggerSwapAnimation();

        // Fokuskan otomatis ke input aktif pertama saat memasuki mode Create/Edit.
        const firstEditable = formEl.querySelector(
            'button.combobox-trigger:not([disabled]), input:not([readonly]):not([type="hidden"]):not([disabled]), select:not([disabled]), textarea:not([readonly]):not([disabled])'
        );
        if (firstEditable instanceof HTMLElement && !firstEditable.closest('[hidden]')) {
            firstEditable.focus();
        }
    }

    // Hanya tutup lewat backdrop jika mousedown dan click keduanya terjadi di backdrop.
    let backdropMouseDown = false;
    backdrop.addEventListener('mousedown', (e) => {
        backdropMouseDown = (e.target === backdrop);
    });

    backdrop.addEventListener('click', (e) => {
        if (!backdropMouseDown || e.target !== backdrop) {
            backdropMouseDown = false;
            return;
        }
        backdropMouseDown = false;
        if (currentMode !== 'view' && isDirtyFlag) {
            return;
        }
        closeToGrid();
    });

    document.body.appendChild(backdrop);

    const buildStackConfig = () => ({
        isDirty: () => false,
        saveButton: {
            get disabled() {
                return activeSaveBtn ? activeSaveBtn.disabled : true;
            },
            getAttribute: (name) => (activeSaveBtn ? activeSaveBtn.getAttribute(name) : null)
        },
        onSave: () => {
            if (currentMode !== 'view' && typeof activeOnSave === 'function') {
                activeOnSave();
            }
        },
        onClose: async () => {
            if (!forceClosing && currentMode === 'edit' && typeof buildView === 'function') {
                if (!(await confirmDiscardIfDirty())) {
                    pushModal(backdrop, buildStackConfig());
                    return;
                }
                await renderViewMode();
                pushModal(backdrop, buildStackConfig());
                return;
            }
            if (!forceClosing && currentMode === 'create' && !(await confirmDiscardIfDirty())) {
                pushModal(backdrop, buildStackConfig());
                return;
            }
            if (cleanupDrag) {
                cleanupDrag();
                cleanupDrag = null;
            }
            backdrop.remove();
        }
    });

    pushModal(backdrop, buildStackConfig());

    try {
        if (initialMode === 'create' && typeof buildEdit === 'function') {
            await renderEditMode(false);
        } else {
            await renderViewMode();
        }
    } catch {
        closeToGrid();
    }
}
