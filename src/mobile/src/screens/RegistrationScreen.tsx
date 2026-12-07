import { useState, useRef } from 'react'
import { View, Text, TextInput, Pressable, ScrollView, Alert, ActivityIndicator, Switch, StyleSheet, KeyboardAvoidingView, Platform } from 'react-native'
import { useNavigation, type NavigationProp } from '@react-navigation/native'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { useFeatureFlag } from '../featureFlags'
import { useBaptism } from '../hooks/useBaptism'
import { colors, spacing, radius, typography } from '../theme/tokens'

interface Church {
  id: string
  name: string
}

const initialChurches: Church[] = [
  { id: '1', name: 'Lagos Island Church' },
  { id: '2', name: 'Surulere Church' },
  { id: '3', name: 'Mainland Church' },
]

// Minimum touch target height (WCAG 44px). No token exists for this in
// theme/tokens.ts, so a single named constant is used instead of literals.
const MIN_TOUCH_TARGET = 44

// No stack navigator is declared in this app and neither
// @react-navigation/stack nor @react-navigation/native-stack is installed,
// so StackNavigationProp is unreachable without a new dependency (out of
// scope). This mirrors its `replace` overload against the declared routes.
type RegistrationStackParamList = {
  Dashboard: undefined
}

type RegistrationNavigationProp = NavigationProp<RegistrationStackParamList> & {
  replace<RouteName extends keyof RegistrationStackParamList>(
    ...args: undefined extends RegistrationStackParamList[RouteName]
      ? [screen: RouteName] | [screen: RouteName, params: RegistrationStackParamList[RouteName]]
      : [screen: RouteName, params: RegistrationStackParamList[RouteName]]
  ): void
}

export const RegistrationScreen = () => {
  const { state: flagState, isLoading: flagLoading } = useFeatureFlag('church.features.memberSelfService')
  const navigation = useNavigation<RegistrationNavigationProp>()
  const queryClient = useQueryClient()
  const { isBaptised, setIsBaptised, baptismalNumber, setBaptismalNumber } = useBaptism()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [selectedChurchId, setSelectedChurchId] = useState('')
  const [isLoading, _setIsLoading] = useState(false)
  const [submitted, setSubmitted] = useState(false)
  const lastTapRef = useRef(Date.now())

  if (flagLoading) {
    return <Text>Loading feature flag...</Text>
  }

  if (flagState === false) {
    return (
      <View style={styles.center}>
        <Text style={styles.message}>Coming soon</Text>
      </View>
    )
  }

  const churches = initialChurches

  const { isLoading: queryIsLoading, isError } = useQuery({
    queryKey: ['member', 'current'],
    queryFn: async () => {
      const res = await fetch('/api/members/current', { credentials: 'include' })
      if (!res.ok) throw new Error('Failed to fetch member')
      return res.json()
    },
  })

  const mutation = useMutation({
    mutationFn: async (data: any) => {
      const lastTap = lastTapRef.current
      const now = Date.now()
      if (now - lastTap < 1000) {
        setSubmitted(true)
        return { error: 'Double tap detected, please wait' }
      }
      lastTapRef.current = now
      setSubmitted(false)
      const response = await fetch('/api/v1/auth/register', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(data),
        credentials: 'include',
      })
      return response.json()
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['member', 'current'] })
      navigation.replace('Dashboard')
    },
    onError: (error: any) => {
      Alert.alert('Error', error.message || 'Registration failed')
    },
  })

  const handleSubmit = () => {
    if (submitted) return
    if (!username || !password || !selectedChurchId) {
      Alert.alert('Error', 'Please fill in all required fields')
      return
    }
    if (isBaptised && !baptismalNumber) {
      Alert.alert('Error', 'Baptismal number is required when baptized')
      return
    }
    mutation.mutate({ username, password, churchId: selectedChurchId, isBaptised, baptismalNumber })
  }

  if (queryIsLoading) {
    return <ActivityIndicator size="large" />
  }

  if (isError) {
    return <Text style={styles.error}>Error loading member data</Text>
  }

  return (
    <KeyboardAvoidingView
      style={styles.flex}
      behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
      keyboardVerticalOffset={Platform.OS === 'ios' ? 64 : 0}
    >
      <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
        <View style={styles.header}>
          <Text style={styles.title}>Register</Text>
        </View>
        <View style={styles.inputGroup}>
          <TextInput
            placeholder="Username (phone/card number)"
            value={username}
            onChangeText={setUsername}
            style={styles.input}
            autoCapitalize="none"
            returnKeyType="next"
            accessibilityLabel="Username, phone or card number"
          />
          <TextInput
            placeholder="Password"
            value={password}
            onChangeText={setPassword}
            secureTextEntry
            style={styles.input}
            returnKeyType="done"
            accessibilityLabel="Password"
          />
        </View>
        <View style={styles.churchGroup}>
          <Text style={styles.label}>Church</Text>
          {churches.map(item => {
            const selected = selectedChurchId === item.id
            return (
              <Pressable
                key={item.id}
                style={[styles.churchButton, selected && styles.churchButtonActive]}
                onPress={() => setSelectedChurchId(item.id)}
                hitSlop={8}
                accessibilityRole="button"
                accessibilityLabel={item.name}
                accessibilityState={{ selected }}
              >
                <Text style={[styles.churchText, selected && styles.churchTextActive]}>{item.name}</Text>
              </Pressable>
            )
          })}
        </View>
        <View style={styles.baptismGroup}>
          <Text style={styles.label}>
            <Text>{isBaptised ? 'I am baptized' : 'I am not baptized'}</Text>
          </Text>
          <View style={styles.switchRow}>
            <Switch
              value={isBaptised}
              onValueChange={setIsBaptised}
              thumbColor={colors.switchThumb}
              trackColor={{ false: colors.switchTrack, true: colors.switchTrack }}
              accessibilityRole="switch"
              accessibilityLabel="Baptized status"
            />
          </View>
          {isBaptised && flagState && (
            <View style={styles.baptismalNumberContainer}>
              <Text style={styles.label}>Baptismal number</Text>
              <TextInput
                placeholder="Baptismal number"
                value={baptismalNumber}
                onChangeText={setBaptismalNumber}
                style={styles.input}
                autoCapitalize="none"
                returnKeyType="done"
                accessibilityLabel="Baptismal number"
              />
            </View>
          )}
        </View>
        <Pressable
          style={[
            styles.submitButton,
            submitted && styles.submitButtonDisabled,
            isLoading && styles.submitButtonDisabled,
          ]}
          onPress={handleSubmit}
          hitSlop={8}
          accessibilityRole="button"
          accessibilityLabel="Submit registration"
          accessibilityState={{ disabled: submitted || isLoading }}
        >
          {isLoading ? (
            <ActivityIndicator size="small" />
          ) : (
            <Text style={styles.submitText}>Submit</Text>
          )}
        </Pressable>
      </ScrollView>
    </KeyboardAvoidingView>
  )
}

const styles = StyleSheet.create({
  flex: {
    flex: 1,
  },
  center: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
  },
  message: {
    fontSize: typography.message,
    color: colors.textSecondary,
  },
  scroll: {
    flexGrow: 1,
    padding: spacing.screen,
  },
  header: {
    marginBottom: spacing.screen,
    alignItems: 'center',
  },
  title: {
    fontSize: typography.title,
    fontWeight: 'bold',
    marginBottom: spacing.titleGap,
  },
  inputGroup: {
    marginBottom: spacing.group,
  },
  input: {
    borderColor: colors.line,
    borderWidth: 1,
    borderRadius: radius.control,
    padding: spacing.control,
    fontSize: typography.body,
    marginBottom: spacing.control,
    minHeight: MIN_TOUCH_TARGET,
  },
  churchGroup: {
    marginBottom: spacing.group,
  },
  label: {
    fontSize: typography.body,
    marginBottom: spacing.labelGap,
  },
  churchButton: {
    borderColor: colors.line,
    borderWidth: 1,
    borderRadius: radius.control,
    padding: spacing.control,
    backgroundColor: colors.surfaceMuted,
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
    marginBottom: spacing.control,
  },
  churchButtonActive: {
    borderWidth: 2,
    borderColor: colors.primary,
  },
  churchText: {
    fontSize: typography.body,
  },
  churchTextActive: {
    fontWeight: 'bold',
  },
  baptismGroup: {
    marginBottom: spacing.group,
  },
  switchRow: {
    minHeight: MIN_TOUCH_TARGET,
    justifyContent: 'center',
  },
  baptismalNumberContainer: {
    marginBottom: spacing.group,
  },
  error: {
    color: colors.error,
    marginBottom: spacing.titleGap,
  },
  submitButton: {
    backgroundColor: colors.primary,
    padding: spacing.button,
    borderRadius: radius.control,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: MIN_TOUCH_TARGET,
    marginTop: spacing.titleGap,
  },
  submitButtonDisabled: {
    backgroundColor: colors.line,
  },
  submitText: {
    color: colors.onPrimary,
    fontSize: typography.body,
  },
})
