import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api } from '../api.js'
import CollegeCards from '../components/CollegeCards.jsx'

export default function CollegeList() {
  const navigate = useNavigate()
  const [data, setData] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  useEffect(() => { api('/college-list').then(setData).catch((e) => setError(e.message)) }, [])
  const change = async () => {
    setBusy(true); setError('')
    try { await api('/college-list/change', { method: 'POST' }); navigate('/counselor') }
    catch (e) { setError(e.message); setBusy(false) }
  }
  if (!data) return error ? <div className="notice error" role="alert">{error}</div> : <p role="status">Loading…</p>
  if (!data.list) return <><h1>Your college list</h1><p className="lead">Your list appears here once you have chosen 3 degrees and your filters with the counselor.</p><Link className="button" to="/counselor">Go to the AI Counselor</Link></>
  const unlock = data.locked_until && new Date(data.locked_until).toLocaleString('en-IN', { dateStyle: 'long', timeStyle: 'short' })
  return (
    <>
      <div className="row head">
        <h1>Your college list</h1>
        <button className="secondary" onClick={change} disabled={!data.can_change || busy}>Change List</button>
      </div>
      <p className="lead">{data.can_change
        ? `You can change this list ${data.changes_left} more ${data.changes_left === 1 ? 'time' : 'times'}.`
        : `You have used both changes. You can change the list again after ${unlock}.`}</p>
      {error && <p className="notice error" role="alert">{error}</p>}
      {data.hidden_by_exam > 0 && <p className="notice">{data.hidden_by_exam} {data.hidden_by_exam === 1 ? 'college is' : 'colleges are'} hidden because your exam result misses the past General category cutoff.</p>}
      <CollegeCards colleges={data.colleges} />
    </>
  )
}
