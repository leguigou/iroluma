/* Langue des pages : celle du navigateur, ou ?l=xx. Les six langues de l'application. */
(function (root) {
  var CODES = { fr: 'Français', en: 'English', es: 'Español', it: 'Italiano', de: 'Deutsch', ja: '日本語' };
  /** Adresse écrite dans les QR Codes et les liens : celle où l'on se trouve. En essai local, l'adresse publique. */
  root.SITE = location.protocol === 'https:' ? location.origin : 'https://iroluma.deloffre.fr';
  root.Langue = {
    /** Applique les textes aux éléments data-t et renvoie ceux de la langue retenue. */
    choisir: function (textes) {
      var asked = new URLSearchParams(location.search).get('l'), l = (navigator.languages || [navigator.language || 'en']).map(function (x) { return x.slice(0, 2).toLowerCase(); }).filter(function (x) { return textes[x]; })[0] || 'en';
      if (textes[asked]) l = asked;
      document.documentElement.lang = l;
      document.querySelectorAll('[data-t]').forEach(function (e) { e.textContent = textes[l][e.dataset.t]; });
      var s = document.createElement('select'); s.className = 'langue'; s.setAttribute('aria-label', 'Language');
      Object.keys(CODES).forEach(function (c) { var o = document.createElement('option'); o.value = c; o.textContent = CODES[c]; o.lang = c; o.selected = c === l; s.append(o); });
      // Le contenu du lien, après le #, est gardé.
      s.onchange = function () { location.href = location.pathname + '?l=' + s.value + location.hash; };
      document.querySelector('header').append(s);
      return Object.assign({ code: l }, textes[l]);
    },
    suite: function () { var l = new URLSearchParams(location.search).get('l'); return CODES[l] ? '?l=' + l : ''; }
  };
})(this);
