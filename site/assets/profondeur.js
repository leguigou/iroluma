/* Profondeur : data-p déplace un élément de haut en bas selon la distance au milieu de l'écran, data-x de gauche à droite.
   Rien ne bouge si le téléphone ou l'ordinateur demande moins d'animations. */
(function () {
  var calme = matchMedia('(prefers-reduced-motion: reduce)'), items = [], prevu = 0;
  function mesurer() {
    items = Array.from(document.querySelectorAll('[data-p],[data-x]')).map(function (e) {
      e.style.setProperty('--dx', '0px'); e.style.setProperty('--dy', '0px');
      var r = e.getBoundingClientRect(); return { e: e, y: r.top + scrollY + r.height / 2, h: r.height, p: +e.dataset.p || 0, x: +e.dataset.x || 0 };
    });
    bouger();
  }
  function bouger() {
    prevu = 0; if (calme.matches) return;
    var milieu = scrollY + innerHeight / 2, petit = innerWidth < 860 ? .6 : 1;
    items.forEach(function (i) {
      var d = i.y - milieu; if (Math.abs(d) > innerHeight * 1.2 + i.h) return;
      // Le premier écran se présente composé : la profondeur n'apparaît qu'en défilant.
      if (i.y < innerHeight) d = -scrollY;
      if (i.p) i.e.style.setProperty('--dy', (d * i.p * petit).toFixed(1) + 'px'); if (i.x) i.e.style.setProperty('--dx', (-d * i.x * petit).toFixed(1) + 'px');
    });
  }
  addEventListener('scroll', function () { if (!prevu) prevu = requestAnimationFrame(bouger); }, { passive: true });
  addEventListener('resize', mesurer); addEventListener('load', mesurer); calme.addEventListener('change', mesurer); mesurer();
})();
