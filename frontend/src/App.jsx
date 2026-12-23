import { Navigate, Outlet, Route, Routes } from 'react-router'
import { useAuth } from './auth/AuthContext.jsx'
import AppLayout from './components/AppLayout.jsx'
import AskPage from './pages/AskPage.jsx'
import AuthPage from './pages/AuthPage.jsx'
import DashboardPage from './pages/DashboardPage.jsx'
import MeetingPage from './pages/MeetingPage.jsx'
import MeetingsPage from './pages/MeetingsPage.jsx'

/** Shows its child routes only to signed-in users, or only to guests. */
function Guard({ guest = false }) {
  const { user, loading } = useAuth()
  if (loading) {
    return <p className="grid min-h-screen place-items-center text-slate-500">Loading…</p>
  }
  if (guest) return user ? <Navigate to="/" replace /> : <Outlet />
  return user ? <Outlet /> : <Navigate to="/login" replace />
}

export default function App() {
  return (
    <Routes>
      <Route element={<Guard guest />}>
        <Route path="/login" element={<AuthPage key="login" mode="login" />} />
        <Route path="/register" element={<AuthPage key="register" mode="register" />} />
      </Route>
      <Route element={<Guard />}>
        <Route element={<AppLayout />}>
          <Route index element={<DashboardPage />} />
          <Route path="/ask" element={<AskPage />} />
          <Route path="/meetings" element={<MeetingsPage />} />
          <Route path="/meetings/:id" element={<MeetingPage />} />
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
