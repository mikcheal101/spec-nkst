import { useState } from 'react'

export const useBaptism = () => {
  const [isBaptised, setIsBaptisedState] = useState(false)
  const [baptismalNumber, setBaptismalNumber] = useState('')

  const setIsBaptised = (value: boolean) => {
    setIsBaptisedState(value)
    if (!value) {
      setBaptismalNumber('')
    }
  }

  const setBaptismalNumberValue = (value: string) => {
    setBaptismalNumber(value)
  }

  return { isBaptised, setIsBaptised, baptismalNumber, setBaptismalNumber: setBaptismalNumberValue }
}