import {
  ChevronRightIcon, FacebookBrandIcon, MapPinIcon, PlusIcon, UserIcon,
} from '../../../components/icons'
import type { Person } from '../../../services/api'
import { formatDate } from '../logic/personDetail'
import { Card, Divider, Field, Muted, StatusBadge } from './PersonDetailPrimitives'

export interface PersonDetailCardsProps {
  person: Person
  baptised: boolean
  age: number | null
  contactEmail?: string
  contactPhone?: string
  churchName?: string
  churchId: string | number | null
  onChurch: (id: string | number) => void
}

export function PersonDetailCards(props: PersonDetailCardsProps) {
  const { person, baptised, age, contactEmail, contactPhone, churchName, churchId } = props
  const record = person.baptismRecord
  const church = person.church
  return (
    <div className="grid grid-cols-2 gap-4">
      <div className="flex flex-col gap-4">
        <Card icon={<UserIcon size={14} />} title="Personal Information">
          <Field label="First name" value={person.firstName} />
          {person.middleName && <Field label="Middle name" value={person.middleName} />}
          <Field label="Last name" value={person.lastName} />
          <Divider />
          <Field label="Gender" value={person.gender} />
          {person.dateOfBirth && (
            <Field label="Date of birth" value={`${formatDate(person.dateOfBirth)} \u00B7 ${age} years`} />
          )}
        </Card>

        <Card icon={<MapPinIcon size={14} />} title="Contact">
          <Field label="Email" value={contactEmail || <Muted text="Not provided" />} />
          <Field label="Phone" value={contactPhone || <Muted text="Not provided" />} />
          <Field label="Address" value={person.address || <Muted text="Not recorded" />} />
        </Card>
      </div>

      <div className="flex flex-col gap-4">
        <Card icon={<FacebookBrandIcon size={14} />} title="Church Affiliation">
          {churchName ? (
            <>
              <Field
                label="Church"
                value={
                  churchId ? (
                    <button className="border-0 bg-none p-0 text-accent-strong font-semibold text-inherit cursor-pointer inline-flex items-center gap-1"onClick={() => props.onChurch(churchId)}
                    >
                      {churchName}
                      <ChevronRightIcon size={12} />
                    </button>
                  ) : churchName
                }
              />
              {church?.address && <Field label="Church address" value={church.address} />}
            </>
          ) : (
            <Field label="Church" value={<Muted text="Not assigned" />} />
          )}
          {person.position && <Field label="Position" value={person.position} />}
        </Card>

        <Card icon={<PlusIcon size={14} />} title="Baptism">
          <Field
            label="Status"
            value={<StatusBadge active={baptised} label={baptised ? 'Communicant' : 'Non-communicant'} />}
          />
          {record && (
            <>
              <Divider />
              {record.dateOfBaptism && (
                <Field label="Date of baptism" value={formatDate(record.dateOfBaptism)!} />
              )}
              {record.serialNumber && (
                <Field label="Serial number" value={`#${record.serialNumber}`} />
              )}
              {record.worshipCenter && (
                <Field label="Worship center" value={record.worshipCenter} />
              )}
              {record.baptizedBy && (
                <Field label="Baptised by" value={record.baptizedBy} />
              )}
              {record.bibleVerse && (
                <Field label="Bible verse" value={record.bibleVerse} />
              )}
              {record.remark && (
                <Field label="Remark" value={record.remark} />
              )}
            </>
          )}
          {!record && !baptised && (
            <div className="text-caption text-ink-muted italic px-0 py-1.5">
              No baptism record available
            </div>
          )}
        </Card>
      </div>
    </div>
  )
}
