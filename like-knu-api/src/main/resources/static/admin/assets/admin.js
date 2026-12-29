// 되돌리기 어려운 버튼은 한 번 더 묻고, 두 번 눌러도 한 번만 보낸다.
document.addEventListener('submit', (event) => {
  const form = event.target;
  const message = event.submitter?.dataset.confirm;
  if (form.dataset.sent || (message && !window.confirm(message))) {
    event.preventDefault();
    return;
  }
  form.dataset.sent = 'true';
});

// 뒤로 가기로 돌아오면 다시 누를 수 있게 한다.
window.addEventListener('pageshow', () => {
  document.querySelectorAll('form').forEach((form) => delete form.dataset.sent);
});

// 저장된 값과 달라진 칸을 표시한다.
document.querySelectorAll('input[data-saved]').forEach((input) => {
  const mark = () => input.classList.toggle('changed', input.value !== input.dataset.saved);
  input.addEventListener('input', mark);
  mark();
});
