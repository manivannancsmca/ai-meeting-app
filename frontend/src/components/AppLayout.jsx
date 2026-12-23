import { useState } from 'react'
import { ChevronsLeft, ChevronsRight, House, LogOut, Sparkles, Video } from 'lucide-react'
import { NavLink, Outlet } from 'react-router'
import { useAuth } from '../auth/AuthContext.jsx'
import { AssistantProvider } from '../hooks/AssistantContext.jsx'
import Avatar from './Avatar.jsx'
import Logo from './Logo.jsx'

// Each phase adds its screens here.
const MENU = [
  { to: '/', label: 'Dashboard', icon: House },
  { to: '/meetings', label: 'Meetings & recordings', icon: Video },
  { to: '/ask', label: 'Ask AI', icon: Sparkles },
]

export default function AppLayout() {
  const { user, logout } = useAuth()
  const [collapsed, setCollapsed] = useState(false)
  const [error, setError] = useState('')

  async function handleLogout() {
    try {
      await logout()
    } catch (e) {
      setError(e.message)
    }
  }

  const hideWhenCollapsed = collapsed ? 'md:sr-only' : ''
  const Chevron = collapsed ? ChevronsRight : ChevronsLeft

  return (
    <div className="flex min-h-screen flex-col md:flex-row">
      <aside
        className={`flex shrink-0 flex-col gap-4 border-b border-slate-200 p-4 md:border-r md:border-b-0 md:p-6 ${collapsed ? 'md:w-24' : 'md:w-72'}`}
      >
        <div className="flex items-center justify-between">
          <div className={collapsed ? 'md:hidden' : ''}>
            <Logo />
          </div>
          <button
            type="button"
            onClick={() => setCollapsed(!collapsed)}
            aria-label={collapsed ? 'Expand menu' : 'Collapse menu'}
            className="hidden rounded-xl border border-slate-200 bg-white p-2.5 hover:bg-slate-100 md:block"
          >
            <Chevron className="size-4" />
          </button>
        </div>

        <nav aria-label="Main" className="flex gap-1 md:mt-4 md:flex-col">
          {MENU.map(({ to, label, icon: Icon }) => (
            <NavLink
              key={to}
              to={to}
              end={to === '/'}
              title={label}
              className={({ isActive }) =>
                `flex flex-1 flex-col items-center gap-1 rounded-xl px-2 py-3 text-center text-xs md:flex-none md:flex-row md:gap-3 md:px-4 md:text-left md:text-base ${isActive ? 'bg-brand-50 font-medium text-brand-700' : 'text-slate-600 hover:bg-slate-100'}`
              }
            >
              <Icon className="size-5 shrink-0" aria-hidden="true" />
              <span className={hideWhenCollapsed}>{label}</span>
            </NavLink>
          ))}
        </nav>

        <div className="flex items-center gap-3 md:mt-auto">
          <Avatar name={user.displayName} className={collapsed ? 'md:hidden' : ''} />
          <span className={`min-w-0 flex-1 truncate text-sm ${hideWhenCollapsed}`}>{user.displayName}</span>
          <button
            type="button"
            onClick={handleLogout}
            aria-label="Sign out"
            title="Sign out"
            className="rounded-xl p-2.5 text-slate-600 hover:bg-slate-100"
          >
            <LogOut className="size-5" />
          </button>
        </div>
        {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
      </aside>

      <main className="min-w-0 flex-1 bg-white p-4 md:p-10">
        <AssistantProvider>
          <Outlet />
        </AssistantProvider>
      </main>
    </div>
  )
}
