// Keyboard-accessible pause / play control for the 3D scene. Pausing stops every
// animation and shows the static posters in place (no layout change). Under
// prefers-reduced-motion the page starts static; "Play 3D" is an explicit opt-in.

export function initMotionToggle({ onPause, onPlay, startPaused }) {
  const btn = document.querySelector('.motion-toggle');
  if (!btn) return { show() {}, hide() {}, set() {} };
  const label = btn.querySelector('.motion-toggle__label');
  const icon = btn.querySelector('use');
  let paused = startPaused;

  const render = () => {
    btn.setAttribute('aria-pressed', String(paused));
    label.textContent = paused ? 'Play 3D' : 'Pause 3D';
    icon.setAttribute('href', paused ? '#i-play' : '#i-pause');
  };
  btn.addEventListener('click', () => {
    paused = !paused;
    render();
    (paused ? onPause : onPlay)();
  });
  render();
  return {
    show() {
      btn.hidden = false;
    },
    hide() {
      btn.hidden = true;
    },
    set(p) {
      paused = p;
      render();
    },
  };
}
