import { ACTION_ORDER, permAction, permActionColor, permissionGroups } from './permissionModel'

interface PermissionTogglesProps {
  selected: string[]
  onToggle: (perm: string) => void
}

export default function PermissionToggles({ selected, onToggle }: PermissionTogglesProps) {
  return (
    <div className="overflow-x-auto perm-table-wrap">
      <table className="w-full border-collapse text-sm perm-table">
        <thead>
          <tr>
            <th className="text-left perm-th-resource">Permission</th>
            {ACTION_ORDER.map((a) => (
              <th key={a} className="text-center text-xs perm-th-action" style={{ color: permActionColor[a] }}>{a.charAt(0).toUpperCase() + a.slice(1)}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {Object.entries(permissionGroups).map(([category, perms]) => (
            <tr key={category}>
              <td className="font-medium text-ink perm-td-resource">{category}</td>
              {perms.map((perm) => {
                const action = permAction(perm)
                return (
                  <td key={perm} className="text-center perm-td-check">
                    <label className={`relative inline-flex h-5 w-9 shrink-0 items-center rounded-pill transition-colors perm-cell-toggle focus-within:outline-none focus-within:ring-2 focus-within:ring-accent focus-within:ring-offset-2 ${selected.includes(perm) ? 'bg-accent' : 'bg-line-strong'}`} data-checked={selected.includes(perm)} style={{ backgroundColor: selected.includes(perm) ? permActionColor[action] : undefined }}>
                      <input type="checkbox" className="sr-only" aria-label={`${category} ${action}`} checked={selected.includes(perm)} onChange={() => onToggle(perm)} />
                      <span className={`inline-block h-3.5 w-3.5 rounded-full bg-white transition-transform perm-cell-track ${selected.includes(perm) ? 'translate-x-toggle' : 'translate-x-1'}`} />
                    </label>
                  </td>
                )
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
