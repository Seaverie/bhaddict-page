'use client'

export function SalesExport({ rows }: { rows: string[][] }) {
  return <button onClick={() => {
    const data = [['Period', 'Currency', 'Orders', 'Gross', 'Refunds', 'Net'], ...rows]
      .map(row => row.map(cell => `"${cell.replaceAll('"', '""')}"`).join(',')).join('\r\n')
    const url = URL.createObjectURL(new Blob([data], { type: 'text/csv;charset=utf-8' }))
    const link = document.createElement('a')
    link.href = url
    link.download = 'bhaddict-sales.csv'
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  }}>Export CSV</button>
}
