/**
 * Helper UI & HTTP terpusat untuk HRMS (GEMINI.md §2.2 & §2.5):
 * - apiFetch(): auto-CSRF dari <meta>, Idempotency-Key opsional, redirect 401 -> /login
 * - showToast(): posisi top-center (sukses/info auto-hilang 4 dtk, error bertahan sampai ditutup)
 * - confirmAction() & promptReasonDialog(): custom dialog konfirmasi & input alasan audit (tanpa window.alert/confirm/prompt)
 * - setButtonBusy() / clearButtonBusy(): disable + aria-busy="true" + cursor: wait + kunci tombol berkonflik
 * - Validasi inline form: setFieldError(), clearFieldError(), validateFormInline() + fokus ke field error pertama
 * - ModalStack: Esc menutup layer paling atas (combobox -> dirty guard -> dialog) & Ctrl+S/Cmd+S memicu Simpan
 * - createSearchableCombobox(): combobox pencarian lengkap dengan navigasi keyboard ArrowUp/Down/Enter/Esc
 * - renderPagination(): paginasi desktop & mobile (< 768px) ringkas 1 baris
 */

const SVG_NS = 'http://www.w3.org/2000/svg';
const modalStack = [];
let openComboboxDropdown = null;
let activeBusyCount = 0;

/**
 * Membaca nilai meta tag pada dokumen (digunakan untuk mengambil CSRF token/header).
 *
 * @param {string} name Nama atribut meta.
 * @returns {string|null} Nilai content meta atau null jika tidak ditemukan.
 */
function readMeta(name) {
    const el = document.querySelector(`meta[name="${name}"]`);
    return el ? el.getAttribute('content') : null;
}

/**
 * Wrapper fetch standar HRMS yang otomatis menyertakan CSRF header, Idempotency-Key opsional,
 * kredensial sesi same-origin, dan redirect otomatis ke /login saat sesi kedaluwarsa (401).
 *
 * @param {string} url URL endpoint target.
 * @param {RequestInit & { idempotencyKey?: string }} [options={}] Opsi fetch tambahan.
 * @returns {Promise<Response>} Respons HTTP dari server.
 * @throws {Error} Melempar error jika server merespons 401 Unauthorized.
 */
export async function apiFetch(url, options = {}) {
    const headers = new Headers(options.headers || {});
    const method = (options.method || 'GET').toUpperCase();

    // Mutasi state (selain GET/HEAD) wajib membawa token CSRF dari Thymeleaf meta untuk mencegah CSRF.
    if (method !== 'GET' && method !== 'HEAD') {
        const csrfToken = readMeta('_csrf');
        const csrfHeader = readMeta('_csrf_header');
        if (csrfToken && csrfHeader) {
            headers.set(csrfHeader, csrfToken);
        }
        if (options.idempotencyKey) {
            headers.set('Idempotency-Key', options.idempotencyKey);
        }
    }

    // Jangan paksa Content-Type JSON untuk FormData agar browser menyertakan boundary multipart otomatis.
    if (options.body && !(options.body instanceof FormData) && !headers.has('Content-Type')) {
        headers.set('Content-Type', 'application/json');
    }

    const response = await fetch(url, {
        ...options,
        headers,
        credentials: 'same-origin'
    });

    // Jika sesi Redis sudah dicabut atau kedaluwarsa, paksa kembali ke halaman login.
    if (response.status === 401) {
        window.location.assign('/login');
        throw new Error('Sesi berakhir. Mengalihkan ke halaman login.');
    }

    return response;
}

/**
 * Menampilkan notifikasi toast di posisi top-center agar selalu terlihat di desktop maupun mobile.
 * Pesan sukses/info otomatis hilang setelah 4 detik; pesan error bertahan sampai ditutup pengguna.
 *
 * @param {string} message Pesan yang ditampilkan ke pengguna.
 * @param {'info'|'success'|'warning'|'danger'} [type='info'] Jenis status toast.
 */
export function showToast(message, type = 'info') {
    const container = document.getElementById('toast-container');
    if (!container) {
        return;
    }
    const toast = document.createElement('div');
    toast.className = `toast show alert alert-${type}`;
    toast.setAttribute('role', type === 'danger' ? 'alert' : 'status');

    // Gunakan textContent (bukan innerHTML) untuk mencegah XSS dari pesan error API.
    const text = document.createElement('span');
    text.textContent = message;
    toast.appendChild(text);

    const closeBtn = document.createElement('button');
    closeBtn.type = 'button';
    closeBtn.className = 'toast-close';
    closeBtn.setAttribute('aria-label', 'Tutup notifikasi');
    closeBtn.textContent = '×';
    closeBtn.addEventListener('click', () => toast.remove());
    toast.appendChild(closeBtn);

    if (type !== 'danger') {
        window.setTimeout(() => {
            if (toast.isConnected) {
                toast.remove();
            }
        }, 4000);
    }

    container.appendChild(toast);
}

/**
 * Mengaktifkan status sibuk pada tombol mutasi (disable, aria-busy, cursor: wait,
 * dan menonaktifkan tombol lain yang berkonflik) untuk mencegah double-submit.
 *
 * @param {HTMLButtonElement|null} button Tombol utama yang memicu aksi.
 * @param {string} [busyText='Memproses...'] Teks progres sementara.
 * @param {Array<HTMLButtonElement|null>} [relatedButtons=[]] Tombol lain pada dialog/baris yang harus ikut dikunci.
 */
export function setButtonBusy(button, busyText = 'Memproses...', relatedButtons = []) {
    if (!button) {
        return;
    }
    if (button.dataset.isBusyActive !== 'true') {
        button.dataset.isBusyActive = 'true';
        button._originalNodes = Array.from(button.childNodes);
        activeBusyCount += 1;
    }
    button.disabled = true;
    button.setAttribute('aria-busy', 'true');
    button.textContent = busyText;

    const lockedPeers = [];
    for (const peer of relatedButtons) {
        if (peer && peer !== button && !peer.disabled) {
            peer.disabled = true;
            lockedPeers.push(peer);
        }
    }
    button._lockedPeers = lockedPeers;
    document.body.classList.add('is-busy');
}

/**
 * Mengembalikan tombol utama, tombol pendamping, dan kursor ke kondisi normal setelah proses selesai atau gagal.
 *
 * @param {HTMLButtonElement|null} button Tombol yang sebelumnya diset sibuk.
 */
export function clearButtonBusy(button) {
    if (!button) {
        return;
    }
    if (button.dataset.isBusyActive === 'true') {
        delete button.dataset.isBusyActive;
        activeBusyCount = Math.max(0, activeBusyCount - 1);
    }
    button.disabled = false;
    button.removeAttribute('aria-busy');
    if (Array.isArray(button._originalNodes)) {
        button.replaceChildren(...button._originalNodes);
        delete button._originalNodes;
    }
    if (Array.isArray(button._lockedPeers)) {
        for (const peer of button._lockedPeers) {
            if (peer) {
                peer.disabled = false;
            }
        }
        delete button._lockedPeers;
    }
    if (activeBusyCount === 0) {
        document.body.classList.remove('is-busy');
    }
}

/**
 * Menandai satu kontrol form atau combobox dengan pesan validasi inline (.is-invalid + .field-error).
 *
 * @param {HTMLElement|null} controlEl Elemen input/select/textarea atau wrapper .combobox.
 * @param {string} message Pesan kesalahan yang ramah pengguna.
 */
export function setFieldError(controlEl, message) {
    if (!controlEl || !message) {
        return;
    }
    const targetInput = controlEl.classList.contains('combobox')
        ? controlEl.querySelector('.combobox-trigger, .combobox-search-input') || controlEl
        : controlEl;

    controlEl.classList.add('is-invalid');
    targetInput.classList.add('is-invalid');
    targetInput.setAttribute('aria-invalid', 'true');

    const fieldWrap = controlEl.closest('.form-field') || controlEl.parentElement;
    if (!fieldWrap) {
        return;
    }
    let errEl = fieldWrap.querySelector(':scope > .field-error[data-inline-error="true"]');
    if (!errEl) {
        errEl = document.createElement('p');
        errEl.className = 'field-error';
        errEl.dataset.inlineError = 'true';
        errEl.setAttribute('role', 'alert');
        fieldWrap.appendChild(errEl);
    }
    errEl.textContent = message;
    errEl.hidden = false;
}

/**
 * Menghapus status error inline dari sebuah kontrol form atau combobox.
 *
 * @param {HTMLElement|null} controlEl Elemen input/select/textarea atau wrapper .combobox.
 */
export function clearFieldError(controlEl) {
    if (!controlEl) {
        return;
    }
    const targetInput = controlEl.classList.contains('combobox')
        ? controlEl.querySelector('.combobox-trigger, .combobox-search-input') || controlEl
        : controlEl;

    controlEl.classList.remove('is-invalid');
    targetInput.classList.remove('is-invalid');
    targetInput.removeAttribute('aria-invalid');

    const fieldWrap = controlEl.closest('.form-field') || controlEl.parentElement;
    const errEl = fieldWrap?.querySelector(':scope > .field-error[data-inline-error="true"]');
    if (errEl) {
        errEl.remove();
    }
}

/**
 * Memvalidasi seluruh field pada form secara inline (tanpa popup balon browser yang kaku),
 * menjalankan validator kustom (mis. untuk searchable combobox wajib), serta langsung
 * mengarahkan fokus ke field error pertama agar pengguna tidak kehilangan konteks.
 *
 * @param {HTMLFormElement|null} formEl Elemen form yang divalidasi.
 * @param {(helpers: { setError: (el: HTMLElement|null, msg: string) => void }) => void} [customValidate] Validator tambahan.
 * @returns {boolean} True jika seluruh field valid.
 */
export function validateFormInline(formEl, customValidate) {
    if (!formEl) {
        return true;
    }
    formEl.setAttribute('novalidate', 'novalidate');

    // Bersihkan error inline sebelumnya & pasang listener pembersih otomatis saat user mengedit.
    formEl.querySelectorAll('input, select, textarea, .combobox').forEach((el) => {
        clearFieldError(el);
        if (el.dataset.inlineCleanBound !== 'true') {
            el.dataset.inlineCleanBound = 'true';
            el.addEventListener('input', () => clearFieldError(el));
            el.addEventListener('change', () => clearFieldError(el));
        }
    });

    let firstInvalidEl = null;
    const recordError = (el, msg) => {
        if (!el) {
            return;
        }
        setFieldError(el, msg);
        if (!firstInvalidEl) {
            firstInvalidEl = el.classList.contains('combobox')
                ? (el.querySelector('.combobox-trigger, .combobox-search-input') || el)
                : el;
        }
    };

    const controls = Array.from(formEl.elements).filter(
        (el) => el instanceof HTMLElement && !el.disabled && !el.closest('[hidden]')
    );

    for (const ctrl of controls) {
        if ('checkValidity' in ctrl && typeof ctrl.checkValidity === 'function' && !ctrl.checkValidity()) {
            const v = ctrl.validity;
            let msg = ctrl.validationMessage || 'Input tidak valid.';
            if (v?.valueMissing) {
                msg = 'Field ini wajib diisi.';
            } else if (v?.typeMismatch && ctrl.type === 'email') {
                msg = 'Masukkan alamat email yang valid.';
            } else if (v?.patternMismatch) {
                msg = 'Format input belum sesuai.';
            } else if (v?.tooShort) {
                msg = `Minimal ${ctrl.minLength} karakter.`;
            } else if (v?.rangeUnderflow) {
                msg = `Nilai minimal adalah ${ctrl.min}.`;
            }
            recordError(ctrl, msg);
        }
    }

    if (typeof customValidate === 'function') {
        customValidate({ setError: recordError });
    }

    if (firstInvalidEl && typeof firstInvalidEl.focus === 'function') {
        firstInvalidEl.focus();
    }
    return !firstInvalidEl;
}

/**
 * Mendaftarkan dialog baru ke Modal Stack dan menyimpan elemen pemicu fokus sebelumnya.
 *
 * @param {HTMLElement} dialogEl Elemen backdrop/dialog yang dibuka.
 * @param {{ isDirty?: () => boolean, onClose?: () => void, saveButton?: HTMLButtonElement, onSave?: () => void }} [options={}] Konfigurasi stack.
 */
export function pushModal(dialogEl, options = {}) {
    const triggerEl = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    modalStack.push({ dialogEl, triggerEl, ...options });
}

/**
 * Menutup hanya lapisan dialog paling atas pada Modal Stack, menghormati proteksi form dirty,
 * lalu mengembalikan fokus ke elemen pemicu agar navigasi keyboard tetap terjaga.
 *
 * @returns {Promise<boolean>} True jika dialog teratas berhasil ditutup.
 */
export async function closeTopModal() {
    const top = modalStack[modalStack.length - 1];
    if (!top) {
        return false;
    }
    if (typeof top.isDirty === 'function' && top.isDirty()) {
        const discard = await confirmAction({
            title: 'Buang perubahan?',
            message: 'Perubahan yang belum disimpan akan hilang.',
            confirmText: 'Buang',
            variant: 'danger'
        });
        if (!discard) {
            return false;
        }
    }
    modalStack.pop();
    if (typeof top.onClose === 'function') {
        await top.onClose();
    } else {
        top.dialogEl.remove();
    }
    // Kembalikan fokus ke pemicu hanya jika dialog benar-benar sudah tertutup dari stack.
    const stillMounted = modalStack.some((m) => m.dialogEl === top.dialogEl);
    if (!stillMounted && top.triggerEl && document.contains(top.triggerEl)) {
        top.triggerEl.focus();
    }
    return !stillMounted;
}

/**
 * Menampilkan dialog konfirmasi custom (pengganti window.confirm yang dilarang standar UX HRMS).
 *
 * @param {object} [params] Konfigurasi dialog konfirmasi.
 * @param {string} [params.title='Konfirmasi'] Judul dialog.
 * @param {string} [params.message='Lanjutkan aksi ini?'] Pesan konfirmasi / ringkasan dampak.
 * @param {string} [params.confirmText='Ya, Lanjutkan'] Label tombol konfirmasi.
 * @param {string} [params.cancelText='Batal'] Label tombol batal.
 * @param {'primary'|'danger'|'success'} [params.variant='primary'] Varian warna tombol konfirmasi.
 * @returns {Promise<boolean>} True jika pengguna menekan konfirmasi.
 */
export function confirmAction({
    title = 'Konfirmasi',
    message = 'Lanjutkan aksi ini?',
    confirmText = 'Ya, Lanjutkan',
    cancelText = 'Batal',
    variant = 'primary'
} = {}) {
    return new Promise((resolve) => {
        const backdrop = document.createElement('div');
        backdrop.className = 'modal-backdrop';

        const dialog = document.createElement('div');
        dialog.className = 'modal-dialog';
        dialog.setAttribute('role', 'alertdialog');
        dialog.setAttribute('aria-modal', 'true');

        const header = document.createElement('div');
        header.className = 'modal-header';

        const heading = document.createElement('h2');
        heading.textContent = title;

        const closeX = document.createElement('button');
        closeX.type = 'button';
        closeX.className = 'modal-close';
        closeX.setAttribute('aria-label', 'Tutup dialog');
        closeX.textContent = '×';

        header.append(heading, closeX);

        const body = document.createElement('p');
        body.className = 'text-secondary-calm';
        body.textContent = message;

        const footer = document.createElement('div');
        footer.className = 'modal-footer';

        const cancelBtn = document.createElement('button');
        cancelBtn.type = 'button';
        cancelBtn.className = 'btn btn-outline';
        cancelBtn.textContent = cancelText;

        const confirmBtn = document.createElement('button');
        confirmBtn.type = 'button';
        confirmBtn.className = `btn btn-${variant}`;
        confirmBtn.textContent = confirmText;

        let settled = false;
        const finish = (result) => {
            if (settled) {
                return;
            }
            settled = true;
            const entryIdx = modalStack.findIndex((m) => m.dialogEl === backdrop);
            const triggerEl = entryIdx >= 0 ? modalStack[entryIdx].triggerEl : null;
            if (entryIdx >= 0) {
                modalStack.splice(entryIdx, 1);
            }
            backdrop.remove();
            if (triggerEl && document.contains(triggerEl)) {
                triggerEl.focus();
            }
            resolve(result);
        };

        closeX.addEventListener('click', () => finish(false));
        cancelBtn.addEventListener('click', () => finish(false));
        confirmBtn.addEventListener('click', () => finish(true));
        backdrop.addEventListener('click', (e) => {
            if (e.target === backdrop) {
                finish(false);
            }
        });

        footer.append(cancelBtn, confirmBtn);
        dialog.append(header, body, footer);
        backdrop.appendChild(dialog);
        document.body.appendChild(backdrop);

        pushModal(backdrop, { onClose: () => finish(false) });
        confirmBtn.focus();
    });
}

/**
 * Menampilkan dialog input alasan wajib (audit trail) untuk aksi sensitif seperti
 * Minta Revisi (NEED_REVISION), Reject, Reopen/Cancel Payroll, atau Nonaktifkan relasi.
 *
 * @param {object} [params] Konfigurasi dialog alasan.
 * @param {string} [params.title='Masukkan Alasan'] Judul dialog.
 * @param {string} [params.message=''] Penjelasan atau ringkasan dampak sebelum eksekusi.
 * @param {string} [params.label='Alasan / Catatan Audit'] Label field textarea.
 * @param {string} [params.placeholder='Tulis alasan singkat yang jelas...'] Placeholder input.
 * @param {string} [params.confirmText='Kirim'] Label tombol konfirmasi.
 * @param {string} [params.cancelText='Batal'] Label tombol batal.
 * @param {'primary'|'danger'|'success'} [params.variant='danger'] Varian warna tombol konfirmasi.
 * @param {boolean} [params.required=true] Apakah alasan wajib diisi.
 * @returns {Promise<string|null>} String alasan yang di-trim, atau null jika dibatalkan.
 */
export function promptReasonDialog({
    title = 'Masukkan Alasan',
    message = '',
    label = 'Alasan / Catatan Audit',
    placeholder = 'Tulis alasan singkat yang jelas...',
    confirmText = 'Konfirmasi',
    cancelText = 'Batal',
    variant = 'danger',
    required = true
} = {}) {
    return new Promise((resolve) => {
        const backdrop = document.createElement('div');
        backdrop.className = 'modal-backdrop';

        const dialog = document.createElement('div');
        dialog.className = 'modal-dialog';
        dialog.setAttribute('role', 'dialog');
        dialog.setAttribute('aria-modal', 'true');

        const header = document.createElement('div');
        header.className = 'modal-header';

        const heading = document.createElement('h2');
        heading.textContent = title;

        const closeX = document.createElement('button');
        closeX.type = 'button';
        closeX.className = 'modal-close';
        closeX.setAttribute('aria-label', 'Tutup dialog');
        closeX.textContent = '×';

        header.append(heading, closeX);

        const form = document.createElement('form');
        form.className = 'stack-form';
        form.setAttribute('novalidate', 'novalidate');

        if (message) {
            const desc = document.createElement('p');
            desc.className = 'text-secondary-calm';
            desc.textContent = message;
            form.appendChild(desc);
        }

        const field = document.createElement('div');
        field.className = 'form-field';

        const labelEl = document.createElement('label');
        const textareaId = `reason-input-${Date.now()}`;
        labelEl.setAttribute('for', textareaId);
        labelEl.textContent = label;

        const textarea = document.createElement('textarea');
        textarea.id = textareaId;
        textarea.rows = 3;
        textarea.placeholder = placeholder;
        if (required) {
            textarea.required = true;
        }
        textarea.addEventListener('input', () => clearFieldError(textarea));

        field.append(labelEl, textarea);
        form.appendChild(field);

        const footer = document.createElement('div');
        footer.className = 'modal-footer';

        const cancelBtn = document.createElement('button');
        cancelBtn.type = 'button';
        cancelBtn.className = 'btn btn-outline';
        cancelBtn.textContent = cancelText;

        const confirmBtn = document.createElement('button');
        confirmBtn.type = 'submit';
        confirmBtn.className = `btn btn-${variant}`;
        confirmBtn.textContent = confirmText;

        footer.append(cancelBtn, confirmBtn);
        form.appendChild(footer);

        let settled = false;
        const finish = (val) => {
            if (settled) {
                return;
            }
            settled = true;
            const entryIdx = modalStack.findIndex((m) => m.dialogEl === backdrop);
            const triggerEl = entryIdx >= 0 ? modalStack[entryIdx].triggerEl : null;
            if (entryIdx >= 0) {
                modalStack.splice(entryIdx, 1);
            }
            backdrop.remove();
            if (triggerEl && document.contains(triggerEl)) {
                triggerEl.focus();
            }
            resolve(val);
        };

        const submitReason = () => {
            const val = textarea.value.trim();
            if (required && !val) {
                setFieldError(textarea, 'Alasan wajib diisi untuk pencatatan audit trail.');
                textarea.focus();
                return;
            }
            finish(val);
        };

        form.addEventListener('submit', (e) => {
            e.preventDefault();
            submitReason();
        });
        closeX.addEventListener('click', () => finish(null));
        cancelBtn.addEventListener('click', () => finish(null));
        backdrop.addEventListener('click', (e) => {
            if (e.target === backdrop) {
                finish(null);
            }
        });

        dialog.append(header, form);
        backdrop.appendChild(dialog);
        document.body.appendChild(backdrop);

        pushModal(backdrop, {
            saveButton: confirmBtn,
            onSave: submitReason,
            onClose: () => finish(null)
        });
        textarea.focus();
    });
}

function createChevronIcon() {
    const svg = document.createElementNS(SVG_NS, 'svg');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('width', '15');
    svg.setAttribute('height', '15');
    svg.setAttribute('fill', 'none');
    svg.setAttribute('stroke', 'currentColor');
    svg.setAttribute('stroke-width', '2');
    svg.setAttribute('stroke-linecap', 'round');
    svg.setAttribute('stroke-linejoin', 'round');
    svg.setAttribute('aria-hidden', 'true');
    svg.setAttribute('class', 'combobox-chevron');

    const poly = document.createElementNS(SVG_NS, 'polyline');
    poly.setAttribute('points', '6 9 12 15 18 9');
    svg.appendChild(poly);
    return svg;
}

function createSearchAddonIcon() {
    const svg = document.createElementNS(SVG_NS, 'svg');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('width', '15');
    svg.setAttribute('height', '15');
    svg.setAttribute('fill', 'none');
    svg.setAttribute('stroke', 'currentColor');
    svg.setAttribute('stroke-width', '2');
    svg.setAttribute('stroke-linecap', 'round');
    svg.setAttribute('stroke-linejoin', 'round');
    svg.setAttribute('aria-hidden', 'true');

    const circle = document.createElementNS(SVG_NS, 'circle');
    circle.setAttribute('cx', '11');
    circle.setAttribute('cy', '11');
    circle.setAttribute('r', '8');
    const line = document.createElementNS(SVG_NS, 'line');
    line.setAttribute('x1', '21');
    line.setAttribute('y1', '21');
    line.setAttribute('x2', '16.65');
    line.setAttribute('y2', '16.65');
    svg.append(circle, line);
    return svg;
}

/**
 * Menormalisasi item opsi combobox agar mendukung pemisahan Nama Utama (kiri) dan Badge Kode/#ID (kanan),
 * termasuk kompatibilitas mundur apabila pemanggil lama hanya mengirim format "KODE — Nama".
 *
 * @param {object} raw Item opsi mentah.
 * @returns {{ raw: object, value: string|number, name: string, code: string, badgeText: string, active: boolean, searchText: string }} Opsi ternormalisasi.
 */
function normalizeComboboxOption(raw) {
    let name = raw.name ? String(raw.name).trim() : '';
    let code = raw.code ? String(raw.code).trim() : '';
    const rawLabel = raw.label !== undefined && raw.label !== null ? String(raw.label).trim() : '';

    if (!name && rawLabel) {
        const sepMatch = rawLabel.split(/\s+[—–-]\s+/);
        if (sepMatch.length >= 2 && !code) {
            code = sepMatch[0].trim();
            name = sepMatch.slice(1).join(' — ').trim();
        } else {
            name = rawLabel;
        }
    }
    if (!name) {
        name = code || `#${raw.value}`;
    }

    const idToken = raw.value !== undefined && raw.value !== null ? `#${raw.value}` : '';
    const badgeText = raw.badge
        ? String(raw.badge)
        : (code || idToken);
    const active = raw.active !== false;
    const searchText = [name, code, idToken, String(raw.value ?? ''), rawLabel]
        .filter(Boolean)
        .join(' ')
        .toLowerCase();

    return {
        raw,
        value: raw.value,
        name,
        code,
        badgeText,
        active,
        searchText
    };
}

/**
 * Membuat searchable combobox bergaya Select Trigger + Floating Search Popover:
 * - Tombol pemicu ala <select> ("-- Pilih ... --" saat kosong, atau Nama terpilih + tombol hapus opsional).
 * - Popover berisi input grup pencarian berikon kaca pembesar ("Ketik nama, kode, atau #ID...").
 * - Baris meta jumlah item cocok (mis. "5 perusahaan") dan filter checkbox "[✓] Hanya Aktif".
 * - Daftar opsi bersih dengan Nama di kiri dan pill kode/#ID monospasi di kanan.
 * - Navigasi keyboard penuh: ArrowDown/ArrowUp, Enter, Tab, dan Esc (terintegrasi Modal Stack).
 *
 * @param {HTMLElement} containerEl Elemen wadah combobox.
 * @param {object} [config={}] Konfigurasi opsi & callback.
 * @param {Array<{ value: string|number, name?: string, code?: string, badge?: string, label?: string, active?: boolean }>} [config.options=[]] Daftar pilihan.
 * @param {string} [config.placeholder='-- Pilih --'] Teks pada tombol trigger saat belum ada pilihan.
 * @param {string} [config.searchPlaceholder] Placeholder input pencarian di dalam popover.
 * @param {string} [config.unitLabel='data'] Satuan penghitung jumlah data (mis. 'perusahaan', 'site', 'unit').
 * @param {boolean} [config.showActiveFilter=true] Tampilkan checkbox filter "Hanya Aktif".
 * @param {boolean} [config.defaultActiveOnly=true] Status centang awal "Hanya Aktif".
 * @param {boolean} [config.allowClear=false] Izinkan menghapus pilihan kembali ke kosong.
 * @param {boolean} [config.inlinePanel=false] Render langsung panel pencarian tanpa tombol trigger (khusus popover eksternal seperti Company Switcher navbar).
 * @param {string|number|null} [config.initialValue=null] Nilai terpilih awal (opsional).
 * @param {(opt: object|null) => void} [config.onSelect] Callback saat opsi dipilih atau dihapus.
 * @returns {{ trigger: HTMLButtonElement|null, input: HTMLElement, focusSearch: () => void, closeList: () => void, getValue: () => string|null, setValue: (val: string|number|null) => void }} API combobox.
 */
export function createSearchableCombobox(containerEl, {
    options = [],
    placeholder = '-- Pilih --',
    searchPlaceholder,
    unitLabel = 'data',
    showActiveFilter = true,
    defaultActiveOnly = true,
    allowClear = false,
    inlinePanel = false,
    initialValue = null,
    onSelect
} = {}) {
    containerEl.replaceChildren();
    containerEl.classList.add('combobox');

    const normalizedOptions = options.map(normalizeComboboxOption);
    let selectedEntry = null;
    let filteredEntries = [];
    let highlightedIdx = -1;
    let onlyActive = Boolean(showActiveFilter && defaultActiveOnly);

    const resolvedSearchPlaceholder = searchPlaceholder
        || `Ketik nama atau #ID ${unitLabel}...`;

    // 1. Trigger Button (disembunyikan hanya jika inlinePanel = true)
    let trigger = null;
    let triggerText = null;
    let clearBtn = null;

    if (!inlinePanel) {
        trigger = document.createElement('button');
        trigger.type = 'button';
        trigger.className = 'combobox-trigger is-placeholder';
        trigger.setAttribute('role', 'combobox');
        trigger.setAttribute('aria-haspopup', 'listbox');
        trigger.setAttribute('aria-expanded', 'false');

        triggerText = document.createElement('span');
        triggerText.className = 'combobox-trigger-text';
        triggerText.textContent = placeholder;

        const rightIcons = document.createElement('span');
        rightIcons.className = 'combobox-trigger-icons';

        if (allowClear) {
            clearBtn = document.createElement('span');
            clearBtn.className = 'combobox-clear-btn';
            clearBtn.setAttribute('role', 'button');
            clearBtn.setAttribute('aria-label', 'Kosongkan pilihan');
            clearBtn.title = 'Kosongkan pilihan';
            clearBtn.textContent = '×';
            clearBtn.hidden = true;
            clearBtn.addEventListener('click', (e) => {
                e.stopPropagation();
                applySelection(null, true);
            });
            rightIcons.appendChild(clearBtn);
        }

        rightIcons.appendChild(createChevronIcon());
        trigger.append(triggerText, rightIcons);
    }

    // 2. Floating Popover Panel
    const panel = document.createElement('div');
    panel.className = `combobox-panel${inlinePanel ? ' is-inline-panel' : ''}`;
    panel.hidden = !inlinePanel;

    const searchWrap = document.createElement('div');
    searchWrap.className = 'combobox-search-wrap';

    const searchGroup = document.createElement('div');
    searchGroup.className = 'combobox-search-group';

    const searchAddon = document.createElement('span');
    searchAddon.className = 'combobox-search-addon';
    searchAddon.appendChild(createSearchAddonIcon());

    const searchInput = document.createElement('input');
    searchInput.type = 'text';
    searchInput.className = 'combobox-search-input';
    searchInput.placeholder = resolvedSearchPlaceholder;
    searchInput.setAttribute('aria-label', resolvedSearchPlaceholder);
    searchInput.setAttribute('autocomplete', 'off');

    searchGroup.append(searchAddon, searchInput);
    searchWrap.appendChild(searchGroup);

    // 3. Meta Bar (Count + Hanya Aktif Checkbox)
    const metaBar = document.createElement('div');
    metaBar.className = 'combobox-meta';

    const countEl = document.createElement('span');
    countEl.className = 'combobox-count';

    metaBar.appendChild(countEl);

    if (showActiveFilter) {
        const filterLabel = document.createElement('label');
        filterLabel.className = 'combobox-active-filter';

        const activeCb = document.createElement('input');
        activeCb.type = 'checkbox';
        activeCb.checked = onlyActive;
        activeCb.addEventListener('change', () => {
            onlyActive = activeCb.checked;
            renderOptions(searchInput.value);
            searchInput.focus();
        });

        const cbText = document.createElement('span');
        cbText.textContent = 'Hanya Aktif';

        filterLabel.append(activeCb, cbText);
        metaBar.appendChild(filterLabel);
    }

    // 4. Options List
    const list = document.createElement('ul');
    list.className = 'combobox-list';
    list.setAttribute('role', 'listbox');

    panel.append(searchWrap, metaBar, list);

    const updateTriggerDisplay = () => {
        if (!trigger || !triggerText) {
            return;
        }
        if (selectedEntry) {
            trigger.classList.remove('is-placeholder');
            triggerText.textContent = selectedEntry.code
                ? `${selectedEntry.name} (${selectedEntry.code})`
                : selectedEntry.name;
            trigger.dataset.selectedValue = String(selectedEntry.value);
            if (clearBtn) {
                clearBtn.hidden = false;
            }
        } else {
            trigger.classList.add('is-placeholder');
            triggerText.textContent = placeholder;
            delete trigger.dataset.selectedValue;
            if (clearBtn) {
                clearBtn.hidden = true;
            }
        }
    };

    let closeFromStack = null;

    const closeList = () => {
        if (inlinePanel) {
            return;
        }
        panel.hidden = true;
        highlightedIdx = -1;
        containerEl.classList.remove('is-open');
        if (trigger) {
            trigger.setAttribute('aria-expanded', 'false');
        }
        if (openComboboxDropdown === closeFromStack) {
            openComboboxDropdown = null;
        }
    };

    closeFromStack = () => {
        closeList();
        trigger?.focus();
    };

    const applySelection = (entry, triggerCallback = true) => {
        selectedEntry = entry || null;
        updateTriggerDisplay();
        clearFieldError(containerEl);
        if (!inlinePanel) {
            closeList();
            window.setTimeout(() => trigger?.focus(), 0);
        } else {
            renderOptions(searchInput.value);
        }
        if (triggerCallback && typeof onSelect === 'function') {
            onSelect(entry ? entry.raw : null);
        }
    };

    const updateHighlight = (nextIdx) => {
        const items = list.querySelectorAll('.combobox-option');
        if (items.length === 0) {
            highlightedIdx = -1;
            return;
        }
        highlightedIdx = ((nextIdx % items.length) + items.length) % items.length;
        items.forEach((el, idx) => {
            const active = idx === highlightedIdx;
            el.classList.toggle('is-highlighted', active);
            if (active) {
                el.scrollIntoView({ block: 'nearest' });
            }
        });
    };

    const renderOptions = (query = '') => {
        list.replaceChildren();
        const q = query.trim().toLowerCase();
        filteredEntries = normalizedOptions.filter((entry) => {
            if (onlyActive && !entry.active) {
                return false;
            }
            return !q || entry.searchText.includes(q);
        });
        highlightedIdx = -1;
        countEl.textContent = `${filteredEntries.length} ${unitLabel}`;

        if (filteredEntries.length === 0) {
            const emptyItem = document.createElement('li');
            emptyItem.className = 'combobox-empty';
            emptyItem.textContent = 'Tidak ada data yang cocok.';
            list.appendChild(emptyItem);
            return;
        }

        filteredEntries.forEach((entry, idx) => {
            const item = document.createElement('li');
            item.className = 'combobox-option';
            const isSelected = Boolean(selectedEntry && String(selectedEntry.value) === String(entry.value));
            if (isSelected) {
                item.classList.add('is-selected');
            }
            if (!entry.active) {
                item.classList.add('is-inactive');
            }
            item.setAttribute('role', 'option');
            item.setAttribute('aria-selected', String(isSelected));

            const nameSpan = document.createElement('span');
            nameSpan.className = 'combobox-option-name';
            nameSpan.textContent = entry.name;
            item.appendChild(nameSpan);

            if (entry.badgeText) {
                const badgeSpan = document.createElement('span');
                badgeSpan.className = 'combobox-option-badge';
                badgeSpan.textContent = entry.badgeText;
                item.appendChild(badgeSpan);
            }

            item.addEventListener('mouseenter', () => {
                highlightedIdx = idx;
                list.querySelectorAll('.combobox-option').forEach((el, i) => {
                    el.classList.toggle('is-highlighted', i === idx);
                });
            });
            item.addEventListener('click', (e) => {
                e.stopPropagation();
                applySelection(entry, true);
            });
            list.appendChild(item);
        });
    };

    const openList = () => {
        if (openComboboxDropdown && openComboboxDropdown !== closeFromStack) {
            openComboboxDropdown();
        }
        panel.hidden = false;
        containerEl.classList.add('is-open');
        if (trigger) {
            trigger.setAttribute('aria-expanded', 'true');
        }
        searchInput.value = '';
        renderOptions('');
        openComboboxDropdown = closeFromStack;
        window.requestAnimationFrame(() => {
            searchInput.focus();
            panel.scrollIntoView({ block: 'nearest' });
        });
    };

    if (trigger) {
        trigger.addEventListener('click', () => {
            if (panel.hidden) {
                openList();
            } else {
                closeList();
            }
        });
        trigger.addEventListener('keydown', (e) => {
            if (e.key === 'ArrowDown' || e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                if (panel.hidden) {
                    openList();
                }
            }
        });
    }

    searchInput.addEventListener('input', () => {
        renderOptions(searchInput.value);
    });

    searchInput.addEventListener('keydown', (e) => {
        if (e.key === 'ArrowDown') {
            e.preventDefault();
            updateHighlight(highlightedIdx + 1);
        } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            updateHighlight(highlightedIdx <= 0 ? filteredEntries.length - 1 : highlightedIdx - 1);
        } else if (e.key === 'Enter') {
            e.preventDefault();
            if (highlightedIdx >= 0 && filteredEntries[highlightedIdx]) {
                applySelection(filteredEntries[highlightedIdx], true);
            } else if (filteredEntries.length === 1) {
                applySelection(filteredEntries[0], true);
            }
        } else if (e.key === 'Tab' && !inlinePanel) {
            closeList();
        }
    });

    if (!inlinePanel) {
        const onDocPointerDown = (e) => {
            if (!containerEl.isConnected) {
                document.removeEventListener('mousedown', onDocPointerDown);
                return;
            }
            if (!panel.hidden && e.target instanceof Node && !containerEl.contains(e.target)) {
                closeList();
            }
        };
        document.addEventListener('mousedown', onDocPointerDown);
    }

    if (initialValue !== null && initialValue !== undefined) {
        const found = normalizedOptions.find((o) => String(o.value) === String(initialValue));
        if (found) {
            selectedEntry = found;
            updateTriggerDisplay();
        }
    }

    if (inlinePanel) {
        renderOptions('');
        containerEl.appendChild(panel);
    } else {
        containerEl.append(trigger, panel);
    }

    return {
        trigger,
        input: trigger || searchInput,
        focusSearch: () => {
            searchInput.value = '';
            renderOptions('');
            searchInput.focus();
        },
        closeList,
        getValue: () => (selectedEntry ? String(selectedEntry.value) : null),
        setValue: (val) => {
            const found = val === null || val === undefined
                ? null
                : normalizedOptions.find((o) => String(o.value) === String(val));
            selectedEntry = found || null;
            updateTriggerDisplay();
            if (inlinePanel) {
                renderOptions('');
            }
        }
    };
}

/**
 * Merender kontrol paginasi responsif (desktop lengkap & mobile < 768px ringkas 1 baris).
 *
 * @param {HTMLElement|null} containerEl Elemen wadah paginasi.
 * @param {{ page?: number, size?: number, itemCount?: number, onPageChange?: (p: number) => void, onSizeChange?: (s: number) => void }} [config={}] State & callback paginasi.
 */
export function renderPagination(containerEl, {
    page = 0,
    size = 20,
    itemCount = 0,
    totalItems = null,
    onPageChange,
    onSizeChange
} = {}) {
    if (!containerEl) {
        return;
    }
    containerEl.replaceChildren();
    containerEl.className = 'pagination-bar';

    const hasTotal = typeof totalItems === 'number' && Number.isFinite(totalItems);
    const total = hasTotal ? Math.max(0, totalItems) : null;
    const totalPages = hasTotal ? Math.max(1, Math.ceil(total / size)) : null;

    const start = itemCount === 0 ? 0 : page * size + 1;
    const end = itemCount === 0 ? 0 : page * size + itemCount;

    const info = document.createElement('div');
    const fullLabel = document.createElement('span');
    fullLabel.className = 'pagination-label-full';
    fullLabel.textContent = hasTotal
        ? `${start} - ${end} dari ${total} data`
        : `Menampilkan ${start}–${end} (Halaman ${page + 1})`;

    const compactLabel = document.createElement('span');
    compactLabel.className = 'pagination-label-compact';
    compactLabel.textContent = hasTotal
        ? `${start} - ${end} dari ${total} data`
        : `${start}–${end} · Hal ${page + 1}`;

    info.append(fullLabel, compactLabel);

    const controls = document.createElement('div');
    controls.className = 'pagination-controls';

    const sizeSelect = document.createElement('select');
    sizeSelect.className = 'pagination-select';
    sizeSelect.setAttribute('aria-label', 'Jumlah baris per halaman');
    for (const s of [10, 20, 50, 100]) {
        const opt = new Option(`${s}/hal`, String(s), false, s === size);
        sizeSelect.appendChild(opt);
    }
    sizeSelect.addEventListener('change', () => {
        if (typeof onSizeChange === 'function') {
            onSizeChange(Number(sizeSelect.value));
        }
    });

    const prevBtn = document.createElement('button');
    prevBtn.type = 'button';
    prevBtn.className = 'btn btn-outline btn-sm';
    prevBtn.setAttribute('aria-label', 'Halaman sebelumnya');
    prevBtn.textContent = 'Prev';
    prevBtn.disabled = page <= 0;
    prevBtn.addEventListener('click', () => {
        if (typeof onPageChange === 'function' && page > 0) {
            onPageChange(page - 1);
        }
    });

    const pagesWrap = document.createElement('div');
    pagesWrap.className = 'pagination-pages';
    if (hasTotal) {
        const pageNumbers = [];
        if (totalPages <= 5) {
            for (let i = 0; i < totalPages; i++) {
                pageNumbers.push(i);
            }
        } else {
            pageNumbers.push(0);
            const winStart = Math.max(1, page - 1);
            const winEnd = Math.min(totalPages - 2, page + 1);
            if (winStart > 1) {
                pageNumbers.push('...');
            }
            for (let i = winStart; i <= winEnd; i++) {
                pageNumbers.push(i);
            }
            if (winEnd < totalPages - 2) {
                pageNumbers.push('...');
            }
            pageNumbers.push(totalPages - 1);
        }
        for (const p of pageNumbers) {
            if (p === '...') {
                const dots = document.createElement('span');
                dots.className = 'pagination-ellipsis';
                dots.textContent = '…';
                pagesWrap.appendChild(dots);
            } else {
                const pBtn = document.createElement('button');
                pBtn.type = 'button';
                pBtn.className = `btn btn-outline btn-sm pagination-page-btn${p === page ? ' is-active' : ''}`;
                pBtn.textContent = String(p + 1);
                pBtn.setAttribute('aria-label', `Halaman ${p + 1}`);
                if (p === page) {
                    pBtn.setAttribute('aria-current', 'page');
                }
                pBtn.addEventListener('click', () => {
                    if (typeof onPageChange === 'function' && p !== page) {
                        onPageChange(p);
                    }
                });
                pagesWrap.appendChild(pBtn);
            }
        }
    }

    const nextBtn = document.createElement('button');
    nextBtn.type = 'button';
    nextBtn.className = 'btn btn-outline btn-sm';
    nextBtn.setAttribute('aria-label', 'Halaman berikutnya');
    nextBtn.textContent = 'Next';
    nextBtn.disabled = hasTotal ? (page + 1 >= totalPages) : (itemCount < size);
    nextBtn.addEventListener('click', () => {
        const canNext = hasTotal ? (page + 1 < totalPages) : (itemCount >= size);
        if (typeof onPageChange === 'function' && canNext) {
            onPageChange(page + 1);
        }
    });

    if (hasTotal) {
        controls.append(sizeSelect, prevBtn, pagesWrap, nextBtn);
    } else {
        controls.append(sizeSelect, prevBtn, nextBtn);
    }
    containerEl.append(info, controls);
}

// Handler keyboard global: Esc menutup dropdown combobox terbuka lebih dulu sebelum dialog teratas;
// Ctrl+S/Cmd+S memicu Simpan hanya pada dialog teratas yang aktif dan tidak sedang sibuk.
document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') {
        if (openComboboxDropdown) {
            event.preventDefault();
            openComboboxDropdown();
            return;
        }
        if (modalStack.length > 0) {
            event.preventDefault();
            closeTopModal();
        }
    }

    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 's') {
        const top = modalStack[modalStack.length - 1];
        if (top && typeof top.onSave === 'function') {
            event.preventDefault();
            if (!top.saveButton || (!top.saveButton.disabled && top.saveButton.getAttribute('aria-busy') !== 'true')) {
                top.onSave();
            }
        }
    }
});
