/** Marks, exam scores and achievements, as copied from the student's own records. */
export default function Academics({ academics }) {
  const exams = [['12th Board', 'Class 12'], ['12th Predicted', 'Class 12, predicted'], ['10th Board', 'Class 10']].filter(([exam]) => academics.marks.some((m) => m.exam_type === exam))
  return (
    <>
      <p><strong>Class 12:</strong> {[academics.percentage != null && `${Number(academics.percentage)}%${academics.published === false ? ' predicted' : ''}`, academics.stream && `${academics.stream} stream`].filter(Boolean).join(', ')}{academics.published === false && ' (result not published yet)'}</p>
      <p><strong>Entrance exams:</strong> {academics.exams.length ? academics.exams.join('; ') : 'None'}</p>
      {academics.achievements.length > 0 && <p><strong>Achievements:</strong> {academics.achievements.join('; ')}</p>}
      <div className="two">
        {exams.map(([exam, title]) => (
          <table key={exam}><thead><tr><th>{title}</th><th>Marks</th></tr></thead>
            <tbody>{academics.marks.filter((m) => m.exam_type === exam).map((m, i) => <tr key={i}><td>{m.subject}</td><td>{Number(m.score)} / {Number(m.maximum_score)}</td></tr>)}</tbody></table>
        ))}
      </div>
    </>
  )
}
