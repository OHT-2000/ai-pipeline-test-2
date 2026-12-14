export function SkipLink() {
  return (
    <a
      href="#main"
      className="skip-link focus-ring"
      onClick={(event) => {
        const main = document.getElementById('main');
        if (main) {
          event.preventDefault();
          main.focus();
          main.scrollIntoView({ block: 'start' });
          window.history.replaceState(window.history.state, '', '#main');
        }
      }}
    >
      Skip to main content
    </a>
  );
}
