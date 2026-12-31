const WORDS = { Met: 'Done', Pending: 'To do', 'Not met': 'Not met', Check: 'Check' }

/** How this college really admits students, and whether the student's exams open it. Always visible. */
export function Admission({ join }) {
  const { route, exam_check: check } = join
  return (
    <div className="admission">
      {route && <dl><div><dt>Entrance exam</dt><dd>{route.exams}</dd></div><div><dt>Counselling</dt><dd>{route.counselling}</dd></div></dl>}
      <p className={`verdict ${check.status.toLowerCase().replace(' ', '-')}`}><strong>{check.title}</strong><span>{check.note}</span></p>
    </div>
  )
}

export default function HowToJoin({ join, source, open }) {
  const list = (
    <>
      {join.route && <p className="route">{join.route.summary}</p>}
      <ol className="steps">
        {join.steps.map((s, i) => (
          <li key={i} className={s.status.toLowerCase().replace(' ', '-')}>
            <span className="grow"><strong>{s.title}</strong>{s.note && <span className="muted">{s.note}</span>}</span>
            <span className="state">{WORDS[s.status]}</span>
          </li>
        ))}
      </ol>
      {source && <p className="muted">Cutoffs checked against <a href={source} target="_blank" rel="noopener noreferrer">this page</a>. Rules change every year, so confirm them with the college.</p>}
    </>
  )
  const progress = <><span>{join.done} of {join.total} done</span><progress value={join.done} max={join.total} aria-hidden="true" /></>
  if (open) return <section className="card join"><div className="row"><h2>How to Join</h2><span className="progress">{progress}</span></div><Admission join={join} />{list}</section>
  return <><Admission join={join} /><details className="join"><summary><strong>How to Join</strong><span className="progress">{progress}</span></summary>{list}</details></>
}
