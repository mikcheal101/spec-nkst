import type { ReactNode } from 'react'
import { cx } from '../../shared/ui/cx'
import {
  tableBase,
  tableBodyCell,
  tableHead,
  tableHeadCell,
  tableWrapper,
} from '../../shared/ui/primitives'

export interface TableColumn<T> {
  /** Row property used by the default cell, and the React key. */
  key: string
  header: string
  render?: (row: T) => ReactNode
  align?: 'start' | 'end'
}

export interface TableProps<T> {
  /** Visible caption. It also names the table for assistive technology. */
  caption: string
  columns: TableColumn<T>[]
  rows: T[]
  rowKey: (row: T) => string
  empty?: string
  loading?: boolean
  className?: string
}

function cellValue<T>(column: TableColumn<T>, row: T): ReactNode {
  if (column.render) return column.render(row)
  const value = (row as Record<string, unknown>)[column.key]
  return value === null || value === undefined ? '' : String(value)
}

function StateRow({ colSpan, message, busy }: { colSpan: number; message: string; busy?: boolean }) {
  return (
    <tr>
      <td colSpan={colSpan} className={cx(tableBodyCell, 'text-center text-ink-secondary')}>
        <span role={busy ? 'status' : undefined}>{message}</span>
      </td>
    </tr>
  )
}

function BodyRow<T>({ row, columns }: { row: T; columns: TableColumn<T>[] }) {
  return (
    <tr className="hover:bg-surface-muted">
      {columns.map((column) => (
        <td
          key={column.key}
          className={cx(
            tableBodyCell,
            'min-w-0 break-words',
            column.align === 'end' && 'text-right',
          )}
        >
          {cellValue(column, row)}
        </td>
      ))}
    </tr>
  )
}

function TableHead<T>({ columns }: { columns: TableColumn<T>[] }) {
  return (
    <thead className={tableHead}>
      <tr>
        {columns.map((column) => (
          <th
            key={column.key}
            scope="col"
            className={cx(tableHeadCell, column.align === 'end' && 'text-right')}
          >
            {column.header}
          </th>
        ))}
      </tr>
    </thead>
  )
}

function TableRows<T>({
  columns,
  rows,
  rowKey,
  empty,
  loading,
}: {
  columns: TableColumn<T>[]
  rows: T[]
  rowKey: (row: T) => string
  empty: string
  loading?: boolean
}) {
  if (loading) return <StateRow colSpan={columns.length} message="Loading records" busy />
  if (rows.length === 0) return <StateRow colSpan={columns.length} message={empty} />
  return (
    <>
      {rows.map((row) => (
        <BodyRow key={rowKey(row)} row={row} columns={columns} />
      ))}
    </>
  )
}

/**
 * Semantic data table with a caption, scoped column headers, and explicit
 * loading and empty rows. The wrapper scrolls on its own axis, so a wide table
 * never pushes the 375px page sideways.
 */
export function Table<T>({
  caption,
  columns,
  rows,
  rowKey,
  empty = 'No records',
  loading,
  className,
}: TableProps<T>) {
  return (
    <div className={cx(tableWrapper, 'min-w-0 max-w-full', className)}>
      <table className={tableBase} aria-busy={loading || undefined}>
        <caption className="border-b border-line px-4 py-3 text-left text-sm font-semibold text-ink">
          {caption}
        </caption>
        <TableHead columns={columns} />
        <tbody>
          <TableRows
            columns={columns}
            rows={rows}
            rowKey={rowKey}
            empty={empty}
            loading={loading}
          />
        </tbody>
      </table>
    </div>
  )
}
