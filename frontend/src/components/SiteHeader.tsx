export function SiteHeader() {
  return (
    <header className="site-header">
      <div className="page-width header-content">
        <a className="brand" href="#dashboard">
          <span className="brand-mark" aria-hidden="true" />
          GreenCharge
        </a>
        <nav className="site-nav" aria-label="Main navigation">
          <a href="#dashboard">Dashboard</a>
          <a href="#reservations">My reservations</a>
        </nav>
      </div>
    </header>
  )
}
