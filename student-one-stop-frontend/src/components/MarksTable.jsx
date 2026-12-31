/** The marks we hold for one exam, so that the student can check them. */
export default function MarksTable({ data, exam }) {
  const record = data.academic_records.find((r) => r.exam_type === exam)
  const marks = data.marks.filter((m) => m.exam_type === exam)
  if (!record) return null
  return (
    <>
      <p className="muted">{[record.board, record.passing_year, record.stream && `${record.stream} stream`, record.overall_percentage != null && `${Number(record.overall_percentage)}%`].filter(Boolean).join(' · ')}</p>
      {marks.length > 0 && <table><thead><tr><th>Subject</th><th>Marks</th></tr></thead>
        <tbody>{marks.map((m, i) => <tr key={i}><td>{m.subject}</td><td>{Number(m.score)} / {Number(m.maximum_score)}</td></tr>)}</tbody></table>}
    </>
  )
}
