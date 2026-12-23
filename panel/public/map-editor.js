document.querySelectorAll('.map-entry-section').forEach(section => {
  const list = section.querySelector('[data-map-list]');
  const template = section.querySelector('[data-map-template]');
  let nextIndex = list.querySelectorAll('[data-map-entry]').length;

  section.querySelector('[data-map-add]').addEventListener('click', () => {
    if (list.querySelectorAll('[data-map-entry]').length >= 500) return;
    const row = template.content.firstElementChild.cloneNode(true);
    row.querySelectorAll('[name]').forEach(field => {
      field.name = field.name.replace('__INDEX__', String(nextIndex));
    });
    nextIndex += 1;
    list.append(row);
    row.querySelector('select')?.focus({ preventScroll: true });
  });

  section.addEventListener('click', event => {
    const remove = event.target.closest('[data-map-remove]');
    if (remove && section.contains(remove)) remove.closest('[data-map-entry]').remove();
  });
});
