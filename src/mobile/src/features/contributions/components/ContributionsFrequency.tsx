// Display-only One-Time/Recurring control (028-platform-stabilization T009:
// extracted from ContributionsFundPicker.tsx to keep it under 180 lines).

import { Text, View } from 'react-native';
import { styles } from './ContributionsSheet.styles';

const FREQUENCY_ONE_TIME = 'One-Time';
const FREQUENCY_RECURRING = 'Recurring';

export function FrequencyControl() {
  return (
    <View testID="contributions-frequency" style={styles.segmented}>
      <View testID="contributions-frequency-one-time" style={styles.segmentSelected}>
        <Text style={styles.segmentSelectedText}>{FREQUENCY_ONE_TIME}</Text>
      </View>
      <View testID="contributions-frequency-recurring" style={styles.segment}>
        <Text style={styles.segmentText}>{FREQUENCY_RECURRING}</Text>
      </View>
    </View>
  );
}
