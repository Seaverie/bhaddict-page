'use client'

import { useState, type ReactNode } from 'react'

export function BrowseTable({ columns, rows }: {
  columns: string[]; rows: { id: string; search: string; group?: string; cells: ReactNode[] }[]
}) {
  const [search, setSearch] = useState('')
  const [filter, setFilter] = useState('')
  const [page, setPage] = useState(0)
  const groups = [...new Set(rows.flatMap(row => row.group ? [row.group] : []))]
  const matches = rows.filter(row => (!filter || row.group === filter) && row.search.toLowerCase().includes(search.trim().toLowerCase()))
  const size = 10
  const current = Math.min(page, Math.max(0, Math.ceil(matches.length / size) - 1))
  return <section className="stack">
    <div className="row">
      <label>Search these results<input type="search" value={search} onChange={event => { setSearch(event.target.value); setPage(0) }} /></label>
      {!!groups.length && <label>Filter<select value={filter} onChange={event => { setFilter(event.target.value); setPage(0) }}>
        <option value="">All</option>{groups.map(group => <option key={group}>{group}</option>)}
      </select></label>}
    </div>
    {matches.length ? <div className="owner-table"><table><thead><tr>{columns.map(column => <th scope="col" key={column}>{column}</th>)}</tr></thead>
      <tbody>{matches.slice(current * size, (current + 1) * size).map(row => <tr key={row.id}>
        {row.cells.map((cell, index) => <td key={columns[index]}>{cell}</td>)}
      </tr>)}</tbody></table></div> : <p role="status">No matching results.</p>}
    {matches.length > size && <div className="row">
      <button disabled={!current} onClick={() => setPage(current - 1)}>Previous results</button>
      <span>Page {current + 1} of {Math.ceil(matches.length / size)}</span>
      <button disabled={(current + 1) * size >= matches.length} onClick={() => setPage(current + 1)}>Next results</button>
    </div>}
  </section>
}
