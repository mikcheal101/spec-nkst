/** One row shown in the portal audit views. Only scalar display fields. */
export interface AuditEventRow {
  id?: string | number
  occurredAt?: string
  actorUserId?: number | string | null
  actorUsername?: string | null
  action?: string
  resourceType?: string
  resourceId?: string | null
  outcome?: string
}

/** One row in the contributions admin audit trail. */
export interface AuditTrailEvent {
  id?: string
  actorId?: string
  action?: string
  entityType?: string
  entityId?: string
  reasonCode?: string
  occurredAt?: string
}

/** Filters for the contributions admin audit trail. */
export interface AuditTrailFilters {
  entityType: string
  action: string
  from: string
  to: string
}
