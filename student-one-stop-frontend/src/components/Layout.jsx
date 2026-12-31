import { NavLink } from 'react-router-dom'

export default function Layout({ children, nav, name, onLogout }) {
  return (
    <>
      <header className="topbar">
        <span className="brand">Student One Stop</span>
        {nav && (
          <nav aria-label="Main">
            <NavLink to="/dashboard">Dashboard</NavLink>
            <NavLink to="/documents">Documents</NavLink>
            <NavLink to="/counselor">AI Counselor</NavLink>
            <NavLink to="/list">List</NavLink>
          </nav>
        )}
        <div className="account">
          {name && <span className="who">{name}</span>}
          <button className="secondary small" onClick={onLogout}>Logout</button>
        </div>
      </header>
      <main>{children}</main>
    </>
  )
}
