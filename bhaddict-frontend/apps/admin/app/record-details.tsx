export function defaults(row: Record<string, unknown>) {
  return Object.fromEntries(Object.entries(row).flatMap<[string, string | number | boolean | string[]]>(([key, value]) => {
    if (typeof value === 'string' || typeof value === 'number' || typeof value === 'boolean') {
      if (typeof value === 'string' && /^\d{4}-\d\d-\d\dT/.test(value)) {
        const timestamp = new Date(Date.parse(value) + 7 * 3_600_000).toISOString().slice(0, 16)
        return [[key, timestamp]]
      }
      return [[key, value]]
    }
    return Array.isArray(value) && value.every(item => typeof item === 'string') ? [[key, value as string[]]] : []
  })) as Record<string, string | number | boolean | string[]>
}

export function RecordDetails({ row }: { row: Record<string, unknown> }) {
  const fields = Object.entries(row).filter(([key, value]) => !/email|phone|account|token|password/i.test(key)
    && (typeof value === 'string' || typeof value === 'number' || typeof value === 'boolean'))
  const receipt = row.receipt && typeof row.receipt === 'object' ? row.receipt as Record<string, unknown> : undefined
  return <dl className="grid gap-1">
    {fields.map(([key, value]) => <div className="row break-all" key={key}><dt className="font-bold">{key.replace(/([a-z])([A-Z])/g, '$1 $2')}</dt><dd>{String(value)}</dd></div>)}
    {receipt && <div><dt className="font-bold">Bakong evidence</dt><dd>
      <RecordDetails row={receipt} />
      {Object.entries(receipt).filter(([key, value]) => /account/i.test(key) && typeof value === 'string').map(([key, value]) =>
        <p key={key}>{key.replace(/([a-z])([A-Z])/g, '$1 $2')} · •••• {String(value).slice(-4)}</p>)}
    </dd></div>}
  </dl>
}
