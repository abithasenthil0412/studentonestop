import { useCallback, useEffect, useState } from 'react'
import { Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { api, collegeToken, setCollegeToken, supabase } from './api.js'
import Layout from './components/Layout.jsx'
import Auth from './pages/Auth.jsx'
import Profile from './pages/Profile.jsx'
import Dashboard from './pages/Dashboard.jsx'
import Documents from './pages/Documents.jsx'
import Counselor from './pages/Counselor.jsx'
import CollegeList from './pages/CollegeList.jsx'
import Apply from './pages/Apply.jsx'
import CollegeDashboard from './pages/CollegeDashboard.jsx'
import CollegeDetails from './pages/CollegeDetails.jsx'

export default function App() {
  const [user, setUser] = useState(undefined) // undefined while we find out
  const atCollegeLogin = useLocation().pathname === '/college' // reachable while a student is logged in in another tab
  const [college, setCollege] = useState(() => !!collegeToken()) // the demo college, logged in in this tab
  const [me, setMe] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    supabase.auth.getSession().then(({ data }) => setUser(data.session?.user ?? null))
    const { data } = supabase.auth.onAuthStateChange((_event, session) => setUser(session?.user ?? null))
    return () => data.subscription.unsubscribe()
  }, [])

  const userId = user?.id
  const load = useCallback(() => {
    setError('')
    api('/me').then(setMe).catch((e) => {
      if (e.status === 401 && collegeToken()) { setCollegeToken(null); setCollege(false) } // the backend was restarted
      else setError(e.message)
    })
  }, [])
  useEffect(() => { setMe(null); if (userId || college) load() }, [userId, college, load])
  const leaveCollege = useCallback(() => { setCollegeToken(null); setCollege(false) }, [])

  const logout = async () => {
    if (college) return leaveCollege()
    // scope "local" signs this device out even when the server cannot be reached
    const { error: failed } = await supabase.auth.signOut()
    if (failed) await supabase.auth.signOut({ scope: 'local' })
  }

  if (!college && user === undefined) return <p className="center" role="status">Loading…</p>
  if (!college && (!user || atCollegeLogin)) return <Auth college={atCollegeLogin} onCollege={(token) => { setCollegeToken(token); setCollege(true) }} />
  if (error || !me) return (
    <Layout onLogout={logout}>
      {error ? <div className="notice error" role="alert">{error} <button className="link" onClick={load}>Try again</button></div> : <p role="status">Loading…</p>}
    </Layout>
  )
  if (me.account_type === 'college') return <Layout onLogout={logout} name="College Login"><CollegeDashboard name={me.profile.college_name} onExpired={logout} /></Layout>
  if (me.account_type === 'new') return <Layout onLogout={logout}><Profile user={user} onSaved={load} /></Layout>
  return (
    <Layout onLogout={logout} name={me.profile.full_name} nav>
      <Routes>
        <Route path="/" element={<Start />} />
        <Route path="/dashboard" element={<Dashboard name={me.profile.full_name} />} />
        <Route path="/documents" element={<Documents />} />
        <Route path="/counselor" element={<Counselor />} />
        <Route path="/list" element={<CollegeList />} />
        <Route path="/list/:id" element={<CollegeDetails />} />
        <Route path="/list/:id/apply" element={<Apply />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </Layout>
  )
}

/** Every login lands here: the dashboard once the college list is ready, otherwise wherever the student left off. */
function Start() {
  const [to, setTo] = useState('')
  const [error, setError] = useState('')
  useEffect(() => {
    Promise.all([api('/onboarding'), api('/college-list')])
      .then(([onboarding, list]) => setTo(list.list ? '/dashboard' : onboarding.complete ? '/counselor' : '/documents'))
      .catch((e) => setError(e.message))
  }, [])
  if (error) return <div className="notice error" role="alert">{error}</div>
  return to ? <Navigate to={to} replace /> : <p role="status">Loading…</p>
}
