import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api.js'
import CollegeCards from '../components/CollegeCards.jsx'

const TOP = 3

export default function Dashboard({ name }) {
  const [data, setData] = useState(null)
  const [error, setError] = useState('')
  useEffect(() => { api('/college-list').then(setData).catch((e) => setError(e.message)) }, [])
  if (!data) return error ? <div className="notice error" role="alert">{error}</div> : <p role="status">Loading…</p>
  if (!data.list) return (
    <>
      <h1>Hello, {name}</h1>
      <p className="lead">Your dashboard is ready as soon as your college list is.</p>
      <Link className="button" to="/">Continue where I left off</Link>
    </>
  )
  const count = data.colleges.length
  return (
    <>
      <section className="welcome">
        <h1>Hello, {name}</h1>
        <p>Your college list is ready, with {count} {count === 1 ? 'college' : 'colleges'} matched to your degrees and filters.</p>
        {data.degrees?.length > 0 && <><h2>Your degrees</h2><ul className="tags">{data.degrees.map((d) => <li key={d}>{d}</li>)}</ul></>}
      </section>
      {data.application_status && <p className="notice">Your application to the demo college: <strong>{data.application_status}</strong></p>}
      <div className="row head">
        <h2>{count > TOP ? 'Your best matches' : 'Your colleges'}</h2>
        <Link className="button" to="/list">See my full list</Link>
      </div>
      <CollegeCards colleges={data.colleges.slice(0, TOP)} />
    </>
  )
}
