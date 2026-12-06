import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { Toaster } from 'react-hot-toast'
import './styles/index.css'
import App from './App'
import { AuthProvider } from './context/AuthContext'
import './shared/i18n/i18n'

const queryClient = new QueryClient({
  defaultOptions: {
    queries: { retry: 1, refetchOnWindowFocus: false },
    mutations: { retry: 0 },
  },
})

createRoot(document.getElementById('root')!).render(
  <QueryClientProvider client={queryClient}>
    <BrowserRouter>
      <AuthProvider>
        <App />
        <Toaster
          position="top-right"
          toastOptions={{
            style: {
              background: '#ffffff',
              color: '#1a1f2b',
              border: '1px solid #e3e8ef',
              borderRadius: '12px',
              fontSize: '0.875rem',
              boxShadow: '0 4px 12px rgba(16, 24, 40, 0.10)',
            },
          }}
        />
      </AuthProvider>
    </BrowserRouter>
  </QueryClientProvider>,
)
