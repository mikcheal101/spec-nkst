import {
  useDeacon,
  useDeleteDeacon,
  useDeleteElder,
  useDeletePerson,
  useElder,
  useMakeChurchAdmin,
  usePerson,
  useUpdateDeacon,
  useUpdateElder,
  useUpdatePerson,
} from '../../../hooks/usePeople'

export const mockMutateAsync = vi.fn()

export const defaultPersonData = {
  id: 1, firstName: 'John', lastName: 'Doe', middleName: 'M', gender: 'Male',
  emailAddress: 'john@test.com', tel: '1234567', dateOfBirth: '1990-01-15', address: '123 St',
  baptised: true, isBaptised: true, admin: false, position: 'Member',
  church: { id: 1, name: 'Grace Church', address: '456 Church St' },
  baptismRecord: { serialNumber: 101, dateOfBaptism: '2015-06-20', worshipCenter: 'Main Hall', baptizedBy: 'Pastor James', bibleVerse: 'John 3:16', remark: 'First baptism' },
}

export function resetPersonDetailMocks() {
  mockMutateAsync.mockReset().mockResolvedValue(undefined)
  vi.mocked(usePerson).mockReturnValue({ data: defaultPersonData, isLoading: false } as any)
  vi.mocked(useDeacon).mockReturnValue({ data: undefined, isLoading: false } as any)
  vi.mocked(useElder).mockReturnValue({ data: undefined, isLoading: false } as any)
  vi.mocked(useUpdatePerson).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useUpdateDeacon).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useUpdateElder).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useDeletePerson).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useDeleteDeacon).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useDeleteElder).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useMakeChurchAdmin).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
}

export function getInputByLabel(labelText: string): HTMLInputElement {
  const labels = document.querySelectorAll('label.mf-label')
  for (const label of labels) {
    if (label.textContent?.trim().startsWith(labelText)) {
      return label.closest('.mf-field')!.querySelector('input, textarea') as HTMLInputElement
    }
  }
  throw new Error(`Label "${labelText}" not found`)
}
