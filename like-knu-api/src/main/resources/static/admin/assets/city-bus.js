const rows = document.getElementById('timetable-rows');
const search = document.getElementById('bus-search');

function filterBuses() {
  const keyword = search.value.trim();
  for (const row of rows.children) {
    row.hidden = !row.querySelector('[name=numbers]').value.includes(keyword);
  }
}

search?.addEventListener('input', filterBuses);
// 검색하다가 Enter를 눌러도 다음 화면으로 넘어가지 않게 한다.
search?.addEventListener('keydown', (event) => {
  if (event.key === 'Enter') event.preventDefault();
});

rows.addEventListener('click', (event) => {
  if (event.target.closest('[data-remove-bus]')) {
    event.target.closest('.timetable-row').remove();
  }
});

document.getElementById('add-bus')?.addEventListener('click', () => {
  search.value = '';
  filterBuses();
  rows.append(document.getElementById('new-bus').content.cloneNode(true));
  rows.lastElementChild.querySelector('input').focus();
});
