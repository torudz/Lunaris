(() => {
  const types = { temp_id: 'item', item_id: 'item', option_id: 'option' };

  function iconNode(url) {
    const box = document.createElement('span');
    box.className = 'item-icon';
    if (!url) {
      box.classList.add('item-icon-missing');
      box.textContent = '◇';
      return box;
    }
    const img = document.createElement('img');
    img.src = url;
    img.alt = '';
    img.width = 32;
    img.height = 32;
    img.addEventListener('error', () => box.replaceChildren('◇'));
    box.append(img);
    return box;
  }

  async function lookup(type, query, signal) {
    const params = new URLSearchParams({ api: 'catalog', type, q: query });
    const response = await fetch(`?${params}`, { credentials: 'same-origin', signal });
    if (!response.ok) throw new Error('Không tải được danh mục.');
    return (await response.json()).results;
  }

  function initPicker(field) {
    if (field.dataset.pickerReady) return;
    field.dataset.pickerReady = '1';
    const type = types[field.name];
    const initialId = field.value;
    field.type = 'hidden';
    field.removeAttribute('required');
    const widget = document.createElement('div');
    widget.className = 'catalog-picker';
    const selected = document.createElement('div');
    selected.className = 'catalog-selected';
    const search = document.createElement('input');
    search.type = 'search';
    search.className = 'catalog-search';
    search.autocomplete = 'off';
    search.placeholder = type === 'item' ? 'Tìm ID hoặc tên vật phẩm…' : 'Tìm ID hoặc tên option…';
    search.setAttribute('aria-label', search.placeholder);
    const results = document.createElement('div');
    results.className = 'catalog-results';
    results.setAttribute('role', 'listbox');
    widget.append(selected, search, results);
    field.closest('label')?.after(widget);

    function showSelected(row) {
      field.value = String(row.id);
      const text = document.createElement('span');
      text.className = 'catalog-selected-text';
      text.textContent = `#${row.id} · ${row.name}${row.icon_id !== null ? ` · icon ${row.icon_id}` : ''}`;
      selected.replaceChildren(iconNode(row.icon_url), text);
      selected.hidden = false;
      search.value = '';
      results.replaceChildren();
    }

    function message(text) {
      const note = document.createElement('p');
      note.className = 'catalog-message';
      note.textContent = text;
      results.replaceChildren(note);
    }

    let pending;
    let controller;
    async function searchNow() {
      controller?.abort();
      controller = new AbortController();
      try {
        const rows = (await lookup(type, search.value.trim(), controller.signal))
          .filter(row => row.id >= Number(field.min || 0) && row.id <= Number(field.max || 2147483647));
        results.replaceChildren();
        if (!rows.length) return message('Không tìm thấy kết quả.');
        for (const row of rows) {
          const choice = document.createElement('button');
          choice.type = 'button';
          choice.className = 'catalog-result';
          choice.setAttribute('role', 'option');
          const name = document.createElement('span');
          name.textContent = `#${row.id} · ${row.name}`;
          const extra = document.createElement('small');
          extra.textContent = row.icon_id === null ? 'Option template' : `Icon ${row.icon_id}`;
          const meta = document.createElement('span');
          meta.append(name, extra);
          choice.append(iconNode(row.icon_url), meta);
          choice.addEventListener('click', () => showSelected(row));
          results.append(choice);
        }
      } catch (error) {
        if (error.name !== 'AbortError') message('Không tải được danh mục. Có thể nhập ID thủ công bên dưới.');
      }
    }
    search.addEventListener('input', () => {
      clearTimeout(pending);
      pending = setTimeout(searchNow, 180);
    });
    search.addEventListener('focus', () => { if (!results.childElementCount) searchNow(); });

    const manual = document.createElement('details');
    manual.className = 'catalog-manual';
    const summary = document.createElement('summary');
    summary.textContent = 'Nhập ID thủ công';
    const manualInput = document.createElement('input');
    manualInput.type = 'number';
    manualInput.min = field.min || '0';
    manualInput.max = field.max || '2147483647';
    manualInput.value = initialId;
    manualInput.setAttribute('aria-label', `${field.name} thủ công`);
    manualInput.addEventListener('input', () => {
      field.value = manualInput.value;
      selected.hidden = true;
    });
    manual.append(summary, manualInput);
    widget.append(manual);

    if (initialId !== '') {
      lookup(type, initialId).then(rows => {
        const row = rows.find(item => String(item.id) === initialId);
        if (row) showSelected(row);
        else {
          selected.hidden = false;
          selected.textContent = `#${initialId} · Không tìm thấy template`;
        }
      }).catch(() => { selected.textContent = `#${initialId}`; });
    } else selected.hidden = true;
    field.form.addEventListener('submit', event => {
      if (field.value !== '') return;
      event.preventDefault();
      search.focus();
      message('Hãy chọn một mục trong kết quả tìm kiếm.');
    });
  }

  function initIconPreview(field) {
    if (field.dataset.iconPreviewReady) return;
    field.dataset.iconPreviewReady = '1';
    const preview = document.createElement('div');
    preview.className = 'icon-field-preview';
    field.closest('label')?.after(preview);
    function update() {
      const id = Number(field.value);
      preview.replaceChildren();
      if (!Number.isInteger(id) || id < 0 || (field.name === 'icon_spec' && id === 0)) return;
      const icon = iconNode(`?asset=item_icon&id=${id}`);
      const caption = document.createElement('span');
      caption.textContent = `Icon #${id}`;
      preview.append(icon, caption);
    }
    field.addEventListener('input', update);
    update();
  }

  function initRewardBuilder(form) {
    const raw = form.querySelector('input[name="options_json"]');
    if (!raw || raw.dataset.builderReady) return;
    raw.dataset.builderReady = '1';
    const label = raw.closest('label');
    if (label?.firstChild) label.firstChild.textContent = 'Option vật phẩm';
    raw.type = 'hidden';
    raw.removeAttribute('required');
    const builder = document.createElement('div');
    builder.className = 'option-builder full';
    const rows = document.createElement('div');
    rows.className = 'option-builder-rows';
    const add = document.createElement('button');
    add.type = 'button';
    add.className = 'modal-trigger';
    add.textContent = '+ Thêm option';
    builder.append(rows, add);
    label.after(builder);

    function addRow(optionId = '', param = 0) {
      const row = document.createElement('div');
      row.className = 'option-builder-row';
      const optionLabel = document.createElement('label');
      optionLabel.textContent = 'Option';
      const optionField = document.createElement('input');
      optionField.type = 'number';
      optionField.name = 'option_id';
      optionField.min = '0';
      optionField.max = '2147483647';
      optionField.value = optionId;
      optionLabel.append(optionField);
      const paramLabel = document.createElement('label');
      paramLabel.textContent = 'Giá trị';
      const paramField = document.createElement('input');
      paramField.type = 'number';
      paramField.name = 'option_param';
      paramField.min = '-1000000000';
      paramField.max = '1000000000';
      paramField.value = param;
      paramLabel.append(paramField);
      const remove = document.createElement('button');
      remove.type = 'button';
      remove.className = 'modal-trigger modal-trigger-danger';
      remove.textContent = 'Bỏ';
      remove.addEventListener('click', () => row.remove());
      row.append(optionLabel, paramLabel, remove);
      rows.append(row);
      initPicker(optionField);
    }

    add.addEventListener('click', () => addRow());
    try {
      const saved = JSON.parse(raw.value || '[]');
      if (Array.isArray(saved)) {
        for (const option of saved) {
          if (Array.isArray(option) && option.length === 2) addRow(option[0], option[1]);
        }
      }
    } catch (_) { /* Existing invalid JSON remains available in the hidden field. */ }
    form.addEventListener('submit', event => {
      const values = [];
      for (const row of rows.children) {
        const optionId = row.querySelector('input[name="option_id"]')?.value;
        const param = row.querySelector('input[name="option_param"]')?.value;
        if (optionId === '' || param === '' || !Number.isInteger(Number(optionId)) || !Number.isInteger(Number(param))) {
          event.preventDefault();
          row.querySelector('.catalog-search')?.focus();
          return;
        }
        values.push([Number(optionId), Number(param)]);
      }
      raw.value = JSON.stringify(values);
    });
  }

  window.initCatalogPickers = form => {
    for (const field of form.querySelectorAll('input[type="number"]')) {
      if (types[field.name]) initPicker(field);
      if (field.name === 'icon_id' || field.name === 'icon_spec') initIconPreview(field);
    }
    if (form.querySelector('input[name="action"][value="reward_add"]')) initRewardBuilder(form);
  };
})();
