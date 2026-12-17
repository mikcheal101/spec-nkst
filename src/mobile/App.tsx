// Mobile shell composition (028-platform-stabilization T009: App.tsx was
// split into src/shell/* so the file stays inside the 180-line view ceiling
// and every function inside 35 lines). State wiring lives in
// `useShellState`; chrome and route mapping live in `ShellChrome`,
// `RouteContent`, and `ShellViews`.

import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { NavigationContainer } from '@react-navigation/native';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import './global.css';
import { ExpiredShell, MainShell } from './src/shell/ShellViews';
import { useShellState } from './src/shell/useShellState';
import type { AppProps } from './src/shell/types';

// Route constants stay exported from this module for embedders.
export * from './src/shell/routes';
export type { AppProps };

const queryClient = new QueryClient();

export default function App(props: AppProps = {}) {
  const shell = useShellState(props);
  return (
    <QueryClientProvider client={queryClient}>
      <SafeAreaProvider>
        <NavigationContainer>
          {shell.sessionExpired ? <ExpiredShell shell={shell} /> : <MainShell shell={shell} />}
        </NavigationContainer>
      </SafeAreaProvider>
    </QueryClientProvider>
  );
}
