(function () {
  var t = localStorage.getItem('uop-theme');
  if (t) {
    document.documentElement.setAttribute('data-theme', t);
  }
})();

function toggleTheme() {
  var d = document.documentElement;
  var t = d.getAttribute('data-theme') === 'dark' ? 'light' : 'dark';
  d.setAttribute('data-theme', t);
  localStorage.setItem('uop-theme', t);
}
