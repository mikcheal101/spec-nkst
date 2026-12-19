/**
 * T035 ProfileView: identity header, contact form routing, photo control
 * states, feedback tones, and the busy save action.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import type { MemberProfile } from '../../api/profileApi';
import {
  ProfileView,
  type ProfilePhotoControl,
  type ProfileViewProps,
} from '../ProfileView';

const PROFILE: MemberProfile = {
  id: 7,
  firstName: 'Ada',
  lastName: 'Okafor',
  memberClass: 'ADULT',
  role: 'MEMBER',
  churchId: 3,
  status: 'ACTIVE',
  phone: '+2348012345678',
  email: 'ada@example.com',
  address: '12 Broad Street',
  photoId: 9,
};

function photo(overrides: Partial<ProfilePhotoControl> = {}): ProfilePhotoControl {
  return {
    previewUri: null,
    consent: false,
    onPick: jest.fn(),
    onToggleConsent: jest.fn(),
    onUpload: jest.fn(),
    ...overrides,
  };
}

function props(overrides: Partial<ProfileViewProps> = {}): ProfileViewProps {
  return {
    profile: PROFILE,
    fields: { phone: PROFILE.phone, email: 'ada@example.com', address: '12 Broad Street' },
    photo: photo(),
    onChangeField: jest.fn(),
    onSave: jest.fn(),
    ...overrides,
  };
}

describe('ProfileView unavailable surface', () => {
  it('renders the sign-in guidance and no actions when the profile is null', () => {
    render(<ProfileView {...props({ profile: null })} />);
    expect(screen.getByTestId('profile-unavailable')).toBeTruthy();
    expect(screen.getByText('Profile unavailable')).toBeTruthy();
    expect(screen.queryByTestId('profile-save')).toBeNull();
  });
});

describe('ProfileView identity and form', () => {
  it('renders the member name, status badge, and field values', () => {
    render(<ProfileView {...props()} />);
    expect(screen.getByText('Ada Okafor')).toBeTruthy();
    expect(screen.getByTestId('profile-status-label').props.children).toBe('ACTIVE');
    expect(screen.getByTestId('profile-phone-input').props.value).toBe(PROFILE.phone);
    expect(screen.getByTestId('profile-email-input').props.value).toBe('ada@example.com');
    expect(screen.getByTestId('profile-address-input').props.value).toBe('12 Broad Street');
  });

  it('configures keyboard types and the multiline address', () => {
    render(<ProfileView {...props()} />);
    expect(screen.getByTestId('profile-phone-input').props.keyboardType).toBe('phone-pad');
    expect(screen.getByTestId('profile-email-input').props.keyboardType).toBe('email-address');
    expect(screen.getByTestId('profile-address-input').props.multiline).toBe(true);
    expect(screen.getByTestId('profile-phone-input').props.placeholder).toBe('+234 801 234 5678');
  });

  it('routes every field edit to onChangeField with its key', () => {
    const onChangeField = jest.fn();
    render(<ProfileView {...props({ onChangeField })} />);
    fireEvent.changeText(screen.getByTestId('profile-phone-input'), '08099999999');
    fireEvent.changeText(screen.getByTestId('profile-email-input'), 'new@example.com');
    fireEvent.changeText(screen.getByTestId('profile-address-input'), 'New address');
    expect(onChangeField.mock.calls).toEqual([
      ['phone', '08099999999'],
      ['email', 'new@example.com'],
      ['address', 'New address'],
    ]);
  });

  it('renders only the field errors that are present', () => {
    render(<ProfileView {...props({ fieldErrors: { phone: 'Phone is required.' } })} />);
    expect(screen.getByTestId('profile-phone-error').props.children).toBe('Phone is required.');
    expect(screen.queryByTestId('profile-email-error')).toBeNull();
    expect(screen.queryByTestId('profile-address-error')).toBeNull();
  });
});

describe('ProfileView photo control', () => {
  it('renders the placeholder and disables upload until a photo is chosen', () => {
    const onPick = jest.fn();
    const onUpload = jest.fn();
    render(<ProfileView {...props({ photo: photo({ onPick, onUpload }) })} />);
    expect(screen.getByTestId('profile-photo-placeholder')).toBeTruthy();
    expect(screen.queryByTestId('profile-photo-preview')).toBeNull();
    expect(screen.getByTestId('profile-photo-upload').props.accessibilityState).toEqual({
      disabled: true,
    });
    fireEvent.press(screen.getByTestId('profile-photo-pick'));
    expect(onPick).toHaveBeenCalledTimes(1);
  });

  it('renders the preview and enables both actions once a photo exists', () => {
    const onPick = jest.fn();
    const onUpload = jest.fn();
    render(
      <ProfileView
        {...props({ photo: photo({ previewUri: 'file:///picked.jpg', onPick, onUpload }) })}
      />,
    );
    const preview = screen.getByTestId('profile-photo-preview');
    expect(preview.props.source).toEqual({ uri: 'file:///picked.jpg' });
    expect(preview.props.accessibilityLabel).toBe('Passport photo preview');
    expect(screen.getByTestId('profile-photo-upload').props.accessibilityState).toEqual({
      disabled: false,
    });
    fireEvent.press(screen.getByTestId('profile-photo-pick'));
    fireEvent.press(screen.getByTestId('profile-photo-upload'));
    expect(onPick).toHaveBeenCalledTimes(1);
    expect(onUpload).toHaveBeenCalledTimes(1);
  });
});

describe('ProfileView photo busy and error states', () => {
  it('marks both photo actions busy while uploading', () => {
    render(
      <ProfileView
        {...props({ photo: photo({ previewUri: 'file:///picked.jpg', uploading: true }) })}
      />,
    );
    expect(screen.getByText('Uploading...')).toBeTruthy();
    expect(screen.getByTestId('profile-photo-pick').props.accessibilityState).toEqual({
      disabled: true,
    });
    expect(screen.getByTestId('profile-photo-upload').props.accessibilityState).toEqual({
      disabled: true,
    });
  });

  it('renders the photo error as an alert', () => {
    render(<ProfileView {...props({ photo: photo({ errorMessage: 'Upload failed.' }) })} />);
    const error = screen.getByTestId('profile-photo-error');
    expect(error.props.children).toBe('Upload failed.');
    expect(error.props.accessibilityRole).toBe('alert');
  });
});

describe('ProfileView photo consent', () => {
  it('renders the consent checkbox unchecked and routes the toggle', () => {
    const onToggleConsent = jest.fn();
    render(<ProfileView {...props({ photo: photo({ onToggleConsent }) })} />);
    const checkbox = screen.getByRole('checkbox', { name: /photo consent/i });
    expect(checkbox.props.accessibilityState).toMatchObject({ checked: false });
    fireEvent.press(checkbox);
    expect(onToggleConsent).toHaveBeenCalledTimes(1);
  });

  it('renders the consent checkbox checked once consent is given', () => {
    render(<ProfileView {...props({ photo: photo({ consent: true }) })} />);
    expect(
      screen.getByRole('checkbox', { name: /photo consent/i }).props.accessibilityState,
    ).toMatchObject({ checked: true });
  });
});

describe('ProfileView form lock', () => {
  it('disables save and the fields while the profile is loading', () => {
    render(<ProfileView {...props({ loading: true })} />);
    expect(screen.getByTestId('profile-save').props.accessibilityState).toEqual({ disabled: true });
    expect(screen.getByTestId('profile-phone-input').props.editable).toBe(false);
  });

  it('disables save for the unhydrated seed profile', () => {
    render(<ProfileView {...props({ profile: { ...PROFILE, id: 0 } })} />);
    expect(screen.getByTestId('profile-save').props.accessibilityState).toEqual({ disabled: true });
  });
});

describe('ProfileView feedback and save', () => {
  it('maps each feedback tone to its title and message', () => {
    const { rerender } = render(
      <ProfileView {...props({ feedback: { tone: 'success', message: 'Saved.' } })} />,
    );
    expect(screen.getByText('Profile saved')).toBeTruthy();
    expect(screen.getByText('Saved.')).toBeTruthy();
    rerender(<ProfileView {...props({ feedback: { tone: 'error', message: 'Denied.' } })} />);
    expect(screen.getByText('Profile not saved')).toBeTruthy();
    rerender(<ProfileView {...props({ feedback: { tone: 'info', message: 'Heads up.' } })} />);
    expect(screen.getByText('Profile')).toBeTruthy();
    expect(screen.getByText('Heads up.')).toBeTruthy();
  });

  it('renders no feedback line when feedback is null', () => {
    render(<ProfileView {...props({ feedback: null })} />);
    expect(screen.queryByTestId('profile-feedback')).toBeNull();
  });

  it('disables save while saving and fires onSave otherwise', () => {
    const onSave = jest.fn();
    const { rerender } = render(<ProfileView {...props({ saving: true, onSave })} />);
    expect(screen.getByText('Saving...')).toBeTruthy();
    expect(screen.getByTestId('profile-save').props.accessibilityState).toEqual({ disabled: true });
    rerender(<ProfileView {...props({ saving: false, onSave })} />);
    expect(screen.getByText('Save profile')).toBeTruthy();
    fireEvent.press(screen.getByTestId('profile-save'));
    expect(onSave).toHaveBeenCalledTimes(1);
  });
});
