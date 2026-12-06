import { useTranslation } from 'react-i18next';
import { GlobeIcon, ChevronDownIcon } from '../../components/icons';

const languages = [
  { code: 'en', label: 'English' },
  { code: 'es', label: 'Español' },
  { code: 'fr', label: 'Français' },
  { code: 'ha', label: 'Hausa' },
  { code: 'ig', label: 'Igbo' },
  { code: 'tiv', label: 'Tiv' },
  { code: 'yo', label: 'Yorùbá' },
];

export default function LanguageSwitcher() {
  const { i18n } = useTranslation();
  const current = languages.find((l) => l.code === i18n.language) || languages[0]
  return (
    <div className="fixed right-4 top-4 z-50 flex items-center gap-1.5 rounded-md border border-line bg-surface/95 px-2 py-1.5 text-xs font-medium text-ink-secondary shadow-card language-switcher">
      <GlobeIcon size={14} className="text-ink-muted" />
      <span className="text-ink-muted">{current.code.toUpperCase()}</span>
      <ChevronDownIcon size={10} className="text-ink-muted" />
      <select
        aria-label="Select language"
        value={i18n.language}
        onChange={(e) => { i18n.changeLanguage(e.target.value); localStorage.setItem('i18nextLng', e.target.value); }}
      >
        {languages.map((l) => (
          <option key={l.code} value={l.code}>{l.label}</option>
        ))}
      </select>
    </div>
  );
}
