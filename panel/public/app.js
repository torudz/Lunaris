(() => {
  const content = document.querySelector('main.content');
  if (!content || typeof HTMLDialogElement === 'undefined') return;

  const currentTab = new URLSearchParams(location.search).get('tab') || 'dashboard';
  const sidebar = document.querySelector('.sidebar');
  const scrollKey = 'nro-panel-scroll';
  const sidebarKey = 'nro-panel-sidebar-scroll';
  const tabScrollKey = `nro-panel-tab-scroll:${currentTab}`;
  let savedContentScroll = null;
  try {
    savedContentScroll = JSON.parse(sessionStorage.getItem(scrollKey) || 'null');
    sessionStorage.removeItem(scrollKey);
    if (savedContentScroll?.tab !== currentTab || Date.now() - savedContentScroll.time >= 30000) {
      const tabValue = sessionStorage.getItem(tabScrollKey);
      const tabY = Number(tabValue);
      savedContentScroll = tabValue !== null && Number.isFinite(tabY)
        ? { tab: currentTab, y: tabY, time: Date.now() } : null;
    }
    const sidebarY = Number(sessionStorage.getItem(sidebarKey));
    if (sidebar && Number.isFinite(sidebarY)) sidebar.scrollTop = sidebarY;
  } catch (_) { /* Storage can be disabled by the browser. */ }

  function saveSidebarScroll() {
    try { sessionStorage.setItem(sidebarKey, String(sidebar?.scrollTop || 0)); } catch (_) { /* Ignore. */ }
  }
  sidebar?.addEventListener('scroll', saveSidebarScroll, { passive: true });
  function visiblePageScroll() {
    return document.querySelector('.edit-dialog[open]')?._scrollY ?? window.scrollY;
  }
  function saveTabScroll() {
    try { sessionStorage.setItem(tabScrollKey, String(visiblePageScroll())); } catch (_) { /* Ignore. */ }
  }
  function rememberScroll() {
    try {
      sessionStorage.setItem(scrollKey, JSON.stringify({ tab: currentTab, y: visiblePageScroll(), time: Date.now() }));
      saveTabScroll();
      saveSidebarScroll();
    } catch (_) { /* Storage can be disabled by the browser. */ }
  }
  function restoreScroll() {
    if (savedContentScroll?.tab === currentTab && Number.isFinite(savedContentScroll.y)) {
      window.scrollTo(0, savedContentScroll.y);
    }
    try {
      const sidebarY = Number(sessionStorage.getItem(sidebarKey));
      if (sidebar && Number.isFinite(sidebarY)) sidebar.scrollTop = sidebarY;
    } catch (_) { /* Ignore. */ }
  }
  window.addEventListener('pageshow', () => requestAnimationFrame(restoreScroll), { once: true });
  window.addEventListener('load', restoreScroll, { once: true });
  window.addEventListener('pagehide', () => { saveSidebarScroll(); saveTabScroll(); });
  document.addEventListener('click', event => {
    const link = event.target.closest('a[href]');
    if (!link || event.defaultPrevented || event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
    const destination = new URL(link.href, location.href);
    if (destination.origin !== location.origin) return;
    saveSidebarScroll();
    if ((destination.searchParams.get('tab') || 'dashboard') === currentTab) rememberScroll();
  }, { capture: true });
  document.addEventListener('submit', event => {
    if (event.defaultPrevented || event.target.querySelector('button[name="action"][value="logout"]')) return;
    rememberScroll();
  }, { capture: true });

  const labels = {
    maintenance: ['Bật hoặc tắt bảo trì', 'Bật hoặc tắt bảo trì'],
    rates: ['Điều chỉnh rate server', 'Điều chỉnh rate server'],
    race: ['Chỉnh lịch Đua Top', 'Chỉnh lịch Đua Top'],
    top_save: ['Tạo bảng top', 'Sửa bảng top'],
    reward_add: ['Thêm phần thưởng', 'Thêm phần thưởng'],
    reward_delete: ['Xóa phần thưởng', 'Xóa phần thưởng'],
    shop_save: ['Tạo shop', 'Sửa shop'],
    shop_tab_save: ['Tạo tab', 'Sửa tab'],
    shop_item_save: ['Thêm món bán', 'Sửa món bán'],
    shop_option_save: ['Thêm option', 'Sửa option'],
    shop_option_delete: ['Xóa option', 'Xóa option'],
    item_template_save: ['Tạo vật phẩm', 'Sửa vật phẩm'],
    map_template_save: ['Sửa map', 'Sửa map'],
    option_template_save: ['Tạo option template', 'Sửa option template'],
    notice_save: ['Thêm thông báo', 'Sửa thông báo'],
    notice_delete: ['Xóa thông báo', 'Xóa thông báo'],
    account_update: ['Sửa tài khoản', 'Sửa tài khoản'],
    account_ban: ['Khóa tài khoản', 'Mở khóa tài khoản']
  };

  const selectedSale = new URLSearchParams(location.search).has('item_id');
  const optionSection = [...content.querySelectorAll('section.card')]
    .find(section => section.querySelector(':scope > h2')?.textContent.trim().startsWith('Option của món bán #'));
  const optionAnchor = optionSection ? document.createComment('shop-options') : null;
  if (optionSection) {
    optionSection.before(optionAnchor);
    optionSection.classList.add('is-modalized');
  }

  function actionName(form) {
    return form.querySelector('input[name="action"]')?.value || '';
  }

  function isExisting(form) {
    return Number(form.querySelector('input[name="id"], input[name="notice_id"]')?.value || 0) > 0;
  }

  function titleFor(form, wrapper) {
    const action = actionName(form);
    if (action === 'account_update') {
      const field = wrapper?.querySelector(':scope > summary')?.firstChild?.textContent.trim();
      return `Sửa ${field || 'tài khoản'}`;
    }
    if (action === 'account_ban') {
      return form.querySelector('input[name="ban"]')?.value === '1' ? 'Khóa tài khoản' : 'Mở khóa tài khoản';
    }
    if (labels[action]) return labels[action][isExisting(form) ? 1 : 0];
    const summary = wrapper?.querySelector(':scope > summary')?.textContent.trim();
    if (summary) return summary;
    const heading = form.closest('section.card')?.querySelector('h2,h3')?.textContent.trim();
    return heading ? `Chỉnh ${heading.toLowerCase()}` : form.querySelector('button[type="submit"], button:not([type])')?.textContent.trim() || 'Chỉnh sửa';
  }

  function makeDialog(form, title, withOptions) {
    const dialog = document.createElement('dialog');
    dialog.className = 'edit-dialog';
    dialog.setAttribute('aria-label', title);
    const frame = document.createElement('div');
    frame.className = 'edit-dialog-frame';
    const header = document.createElement('header');
    header.className = 'edit-dialog-header';
    const heading = document.createElement('div');
    heading.innerHTML = '<span class="edit-dialog-kicker">NRO CONTROL</span>';
    const h2 = document.createElement('h2');
    h2.textContent = title;
    heading.append(h2);
    const close = document.createElement('button');
    close.type = 'button';
    close.className = 'edit-dialog-close';
    close.setAttribute('aria-label', 'Đóng cửa sổ');
    close.textContent = '×';
    close.addEventListener('click', () => dialog.close());
    header.append(heading, close);
    const body = document.createElement('div');
    body.className = 'edit-dialog-body';
    body.append(form);
    window.initCatalogPickers?.(form);
    if (withOptions && optionSection) {
      optionSection.classList.add('in-dialog');
      body.append(optionSection);
    }
    frame.append(header, body);
    dialog.append(frame);
    dialog.addEventListener('click', event => {
      if (event.target === dialog) dialog.close();
    });
    dialog.addEventListener('close', () => {
      if (withOptions && optionSection && optionAnchor) {
        optionSection.classList.remove('in-dialog');
        optionAnchor.after(optionSection);
      }
      dialog.remove();
      dialog._opener?.focus({ preventScroll: true });
      if (Number.isFinite(dialog._scrollY)) {
        window.scrollTo(0, dialog._scrollY);
        requestAnimationFrame(() => window.scrollTo(0, dialog._scrollY));
      }
    });
    return dialog;
  }

  let autoOpen = null;
  const forms = [...content.querySelectorAll('form[method="post"]')];
  const formCounts = new WeakMap();
  for (const form of forms) {
    if (form.parentElement?.matches('details')) {
      const parent = form.parentElement;
      formCounts.set(parent, (formCounts.get(parent) || 0) + 1);
    }
  }
  for (const form of forms) {
    const action = actionName(form);
    const wrapper = form.parentElement?.matches('details') ? form.parentElement : null;
    const singleForm = wrapper && formCounts.get(wrapper) === 1;
    const direct = singleForm && !wrapper.classList.contains('shop-library');
    const title = titleFor(form, wrapper);
    const trigger = document.createElement('button');
    trigger.type = 'button';
    trigger.className = 'modal-trigger';
    if (form.querySelector('button.danger')) trigger.classList.add('modal-trigger-danger');
    trigger.textContent = direct ? (wrapper.querySelector(':scope > summary')?.textContent.trim() || title) : title;
    const submit = form.querySelector('button[type="submit"], button:not([type])');
    if (submit?.disabled) {
      trigger.disabled = true;
      trigger.title = submit.title;
    }
    if (direct) wrapper.replaceWith(trigger);
    else form.replaceWith(trigger);
    trigger.addEventListener('click', () => {
      const scrollY = window.scrollY;
      const withOptions = action === 'shop_item_save' && isExisting(form) && !!optionSection;
      const dialog = makeDialog(form, title, withOptions);
      dialog._opener = trigger;
      dialog._scrollY = scrollY;
      content.closest('.main-area').append(dialog);
      dialog.showModal();
      dialog.querySelector('input:not([type="hidden"]), select, textarea, button')?.focus({ preventScroll: true });
      window.scrollTo(0, scrollY);
      requestAnimationFrame(() => window.scrollTo(0, scrollY));
    });
    if ((action === 'shop_item_save' && isExisting(form) && selectedSale)
      || (action === 'item_template_save' && new URLSearchParams(location.search).has('id'))
      || (action === 'map_template_save' && new URLSearchParams(location.search).has('id'))
      || (action === 'option_template_save' && new URLSearchParams(location.search).has('option_id'))) {
      autoOpen = trigger;
    }
  }

  for (const details of content.querySelectorAll('details.shop-option-edit')) {
    const actions = document.createElement('div');
    actions.className = 'modal-inline-actions';
    actions.append(...details.querySelectorAll('.modal-trigger'));
    details.replaceWith(actions);
  }

  requestAnimationFrame(() => {
    restoreScroll();
    autoOpen?.click();
  });
})();
