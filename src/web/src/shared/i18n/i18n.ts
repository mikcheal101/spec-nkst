import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';
import en from './en.json';
import es from './es.json';
import ha from './ha.json';
import ig from './ig.json';
import tiv from './tiv.json';
import yo from './yo.json';
import fr from './fr.json';

const stored = localStorage.getItem('i18nextLng');
const valid = ['en', 'es', 'fr', 'ha', 'ig', 'tiv', 'yo'];

i18n.use(initReactI18next).init({
  resources: {
    en: { translation: en },
    es: { translation: es },
    fr: { translation: fr },
    ha: { translation: ha },
    ig: { translation: ig },
    tiv: { translation: tiv },
    yo: { translation: yo },
  },
  lng: stored && valid.includes(stored) ? stored : 'en',
  fallbackLng: 'en',
  interpolation: { escapeValue: false },
});

export default i18n;
