// Mobile menu and active-section highlighting. Works without the 3D scene.

export function initNav(store) {
  const toggle = document.querySelector('.nav-toggle');
  const links = document.getElementById('nav-links');
  if (toggle && links) {
    const setOpen = (open) => {
      links.classList.toggle('is-open', open);
      toggle.setAttribute('aria-expanded', String(open));
      toggle.querySelector('use')?.setAttribute('href', open ? '#i-close' : '#i-menu');
    };
    toggle.addEventListener('click', () => setOpen(!links.classList.contains('is-open')));
    links.addEventListener('click', (e) => {
      if (e.target.closest('a')) setOpen(false);
    });
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && links.classList.contains('is-open')) {
        setOpen(false);
        toggle.focus();
      }
    });
    document.addEventListener('click', (e) => {
      if (!e.target.closest('.nav')) setOpen(false);
    });
  }

  // Highlight the nav link of the chapter in view (aria-current="true").
  const map = { twofa: '#features', passwords: '#features', backup: '#backup', security: '#security', privacy: '#security' };
  const navLinks = [...document.querySelectorAll('.nav-links a[href^="#"]')];
  const chapters = [...document.querySelectorAll('[data-chapter]')];
  const io = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        if (!entry.isIntersecting) continue;
        const id = entry.target.dataset.chapter;
        store.set({ activeChapter: id });
        const href = map[id];
        for (const a of navLinks) {
          if (a.getAttribute('href') === href) a.setAttribute('aria-current', 'true');
          else a.removeAttribute('aria-current');
        }
      }
    },
    { rootMargin: '-45% 0px -50% 0px' },
  );
  chapters.forEach((c) => io.observe(c));
}
