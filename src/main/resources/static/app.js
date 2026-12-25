// Petites améliorations sans dépendance : confirmations, montants rapides, anti double clic.
document.addEventListener('submit', function (e) {
  var f = e.target;
  var msg = f.getAttribute('data-confirm');
  if (msg && !window.confirm(msg)) { e.preventDefault(); return; }
  if (f.hasAttribute('data-once')) {
    var b = f.querySelector('button[type=submit], button:not([type])');
    if (b) {
      if (f.getAttribute('data-envoye') === '1') { e.preventDefault(); return; }
      f.setAttribute('data-envoye', '1');
      var occupe = b.getAttribute('data-occupe');
      setTimeout(function () { if (occupe) b.textContent = occupe; b.disabled = true; }, 0);
    }
  }
});
document.addEventListener('click', function (e) {
  var t = e.target.closest('[data-montant]');
  if (!t) return;
  var champ = document.getElementById('montant');
  if (champ) { champ.value = t.getAttribute('data-montant'); }
  document.querySelectorAll('[data-montant]').forEach(function (x) { x.classList.remove('choisi'); });
  t.classList.add('choisi');
  var total = document.getElementById('total');
  if (total) total.textContent = t.getAttribute('data-montant') + ' DH';
});
document.addEventListener('input', function (e) {
  if (e.target.id === 'montant') {
    var total = document.getElementById('total');
    if (total) total.textContent = (e.target.value || '0') + ' DH';
  }
});
