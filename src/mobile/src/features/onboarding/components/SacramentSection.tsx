// Baptism and Holy communion sections (028-platform-stabilization T009:
// split out of OnboardingScreen.tsx so every function stays under 35 lines).

import { Pressable, Text, TextInput, View } from 'react-native';
import { styles } from './OnboardingScreen.styles';
import type { BaptismStatus, CommunicantStatus } from '../api/model';
import type { OnboardingForm } from '../hooks/useOnboardingForm';

interface SacramentOption<T extends string> {
  value: T;
  label: string;
  text: string;
}

const BAPTISM_OPTIONS: readonly SacramentOption<BaptismStatus>[] = [
  { value: 'baptized', label: 'Baptized option', text: 'Baptized' },
  { value: 'not_baptized', label: 'Not baptized option', text: 'Not baptized' },
];

const COMMUNION_OPTIONS: readonly SacramentOption<CommunicantStatus>[] = [
  { value: 'communicant', label: 'Communicant option', text: 'Communicant' },
  { value: 'not_communicant', label: 'Not communicant option', text: 'Not communicant' },
];

function OptionRow<T extends string>({
  options,
  selected,
  onSelect,
}: {
  options: readonly SacramentOption<T>[];
  selected: T | null;
  onSelect: (value: T) => void;
}) {
  return (
    <View style={styles.optionRow}>
      {options.map((option, index) => (
        <Pressable
          key={option.value}
          onPress={() => onSelect(option.value)}
          accessibilityRole="button"
          accessibilityLabel={option.label}
          accessibilityState={{ selected: selected === option.value }}
          style={index === options.length - 1 ? styles.optionButtonLast : styles.optionButton}
        >
          <Text>{option.text}</Text>
        </Pressable>
      ))}
    </View>
  );
}

interface SacramentSectionProps<T extends string> {
  title: string;
  options: readonly SacramentOption<T>[];
  selected: T | null;
  onSelect: (value: T) => void;
  detailsShown: boolean;
  dateLabel: string;
  dateValue: string;
  onDateChange: (value: string) => void;
  placeLabel: string;
  placeValue: string;
  onPlaceChange: (value: string) => void;
}

function SacramentSection<T extends string>(props: SacramentSectionProps<T>) {
  return (
    <>
      <Text accessibilityRole="header" style={styles.sectionHeader}>
        {props.title}
      </Text>
      <OptionRow options={props.options} selected={props.selected} onSelect={props.onSelect} />
      {props.detailsShown && (
        <View>
          <TextInput
            accessibilityLabel={props.dateLabel}
            placeholder={props.dateLabel}
            value={props.dateValue}
            onChangeText={props.onDateChange}
            returnKeyType="next"
            style={styles.input}
          />
          <TextInput
            accessibilityLabel={props.placeLabel}
            placeholder={props.placeLabel}
            value={props.placeValue}
            onChangeText={props.onPlaceChange}
            returnKeyType="next"
            style={styles.input}
          />
        </View>
      )}
    </>
  );
}

export function BaptismSection({ form }: { form: OnboardingForm }) {
  return (
    <SacramentSection
      title="Baptism"
      options={BAPTISM_OPTIONS}
      selected={form.baptismStatus}
      onSelect={(value) => form.setField('baptismStatus', value)}
      detailsShown={form.baptismStatus === 'baptized'}
      dateLabel="Baptism date"
      dateValue={form.baptismDate}
      onDateChange={(value) => form.setField('baptismDate', value)}
      placeLabel="Baptism place"
      placeValue={form.baptismPlace}
      onPlaceChange={(value) => form.setField('baptismPlace', value)}
    />
  );
}

export function CommunionSection({ form }: { form: OnboardingForm }) {
  return (
    <SacramentSection
      title="Holy communion"
      options={COMMUNION_OPTIONS}
      selected={form.communicantStatus}
      onSelect={(value) => form.setField('communicantStatus', value)}
      detailsShown={form.communicantStatus === 'communicant'}
      dateLabel="Communicant date"
      dateValue={form.communicantDate}
      onDateChange={(value) => form.setField('communicantDate', value)}
      placeLabel="Communicant place"
      placeValue={form.communicantPlace}
      onPlaceChange={(value) => form.setField('communicantPlace', value)}
    />
  );
}
