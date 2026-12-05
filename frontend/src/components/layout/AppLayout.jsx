import { useEffect, useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router-dom'
import {
  ArrowLeftRight,
  Bell,
  BookOpen,
  Bookmark,
  FolderOpen,
  LayoutDashboard,
  Library,
  LogOut,
  Menu,
  ShieldCheck,
  User,
  Users,
  Wallet,
  X,
} from 'lucide-react'
import { useAuth } from '../../context/AuthContext'
import { notificationsApi } from '../../api'
import { LIBRARY_NAME } from '../../utils/config'
import Avatar from '../ui/Avatar'

const studentNav = [
  { to: '/', label: 'Dashboard', icon: LayoutDashboard, end: true },
  { to: '/books', label: 'Browse books', icon: BookOpen },
  { to: '/my-books', label: 'My books', icon: Bookmark },
  { to: '/dues', label: 'Fines & fees', icon: Wallet },
]

const adminNav = [
  { to: '/admin', label: 'Dashboard', icon: LayoutDashboard, end: true },
  { to: '/admin/circulation', label: 'Circulation', icon: ArrowLeftRight },
  { to: '/admin/books', label: 'Books', icon: BookOpen },
  { to: '/admin/categories', label: 'Categories', icon: FolderOpen },
  { to: '/admin/students', label: 'Students', icon: Users },
  { to: '/admin/staff', label: 'Staff', icon: ShieldCheck },
]

function NavItem({ to, label, icon: Icon, end, badge, onClick }) {
  return (
    <NavLink
      to={to}
      end={end}
      onClick={onClick}
      className={({ isActive }) =>
        `flex items-center gap-3 rounded-md px-3 py-2 text-sm transition-colors ${
          isActive ? 'bg-stone-100 font-medium text-stone-900' : 'text-stone-600 hover:bg-stone-50 hover:text-stone-900'
        }`
      }
    >
      <Icon className="size-4" strokeWidth={1.75} />
      <span className="flex-1">{label}</span>
      {badge > 0 && (
        <span className="tabular rounded bg-stone-900 px-1.5 text-[11px] leading-5 font-medium text-white">
          {badge > 99 ? '99+' : badge}
        </span>
      )}
    </NavLink>
  )
}

export default function AppLayout() {
  const { isAdmin, profile, session, logout } = useAuth()
  const location = useLocation()
  const [menuOpen, setMenuOpen] = useState(false)
  const [unread, setUnread] = useState(0)

  const base = isAdmin ? '/admin' : ''
  const nav = isAdmin ? adminNav : studentNav

  // refresh the badge whenever the user moves between pages
  useEffect(() => {
    let ignore = false
    notificationsApi
      .unreadCount()
      .then((res) => !ignore && setUnread(res?.count ?? 0))
      .catch(() => {})
    return () => {
      ignore = true
    }
  }, [location.pathname])

  const closeMenu = () => setMenuOpen(false)

  const sidebar = (
    <div className="flex h-full flex-col">
      <div className="flex h-16 items-center gap-2.5 border-b border-stone-200 px-5">
        <span className="flex size-8 items-center justify-center rounded-md bg-stone-900 text-white">
          <Library className="size-4" strokeWidth={1.75} />
        </span>
        <div className="leading-tight">
          <p className="text-sm font-semibold">{LIBRARY_NAME}</p>
          <p className="text-xs text-stone-500">{isAdmin ? 'Librarian' : 'Student'}</p>
        </div>
      </div>

      <nav className="flex-1 space-y-0.5 overflow-y-auto px-3 py-4">
        {nav.map((item) => (
          <NavItem key={item.to} {...item} onClick={closeMenu} />
        ))}
        <div className="my-3 border-t border-stone-100" />
        <NavItem to={`${base}/notifications`} label="Notifications" icon={Bell} badge={unread} onClick={closeMenu} />
        <NavItem to={`${base}/profile`} label="Profile" icon={User} onClick={closeMenu} />
      </nav>

      <div className="flex items-center gap-3 border-t border-stone-200 px-4 py-3">
        <Avatar name={profile?.name ?? session?.email} src={profile?.avatar} size="size-8" />
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-medium">{profile?.name ?? '…'}</p>
          <p className="truncate text-xs text-stone-500">{session?.email}</p>
        </div>
        <button
          onClick={logout}
          title="Log out"
          aria-label="Log out"
          className="rounded-md p-1.5 text-stone-500 hover:bg-stone-100 hover:text-stone-900"
        >
          <LogOut className="size-4" />
        </button>
      </div>
    </div>
  )

  return (
    <div className="min-h-screen lg:pl-60">
      {/* desktop sidebar */}
      <aside className="fixed inset-y-0 left-0 hidden w-60 border-r border-stone-200 bg-white lg:block">{sidebar}</aside>

      {/* mobile drawer */}
      {menuOpen && (
        <div className="fixed inset-0 z-40 lg:hidden">
          <div className="absolute inset-0 bg-stone-900/40" onClick={closeMenu} />
          <aside className="absolute inset-y-0 left-0 w-64 bg-white shadow-lg">
            <button onClick={closeMenu} className="absolute top-5 right-3 p-1 text-stone-500" aria-label="Close menu">
              <X className="size-4" />
            </button>
            {sidebar}
          </aside>
        </div>
      )}

      <header className="sticky top-0 z-30 flex h-14 items-center gap-3 border-b border-stone-200 bg-white px-4 lg:hidden">
        <button onClick={() => setMenuOpen(true)} className="rounded-md p-1.5 text-stone-600 hover:bg-stone-100" aria-label="Open menu">
          <Menu className="size-5" />
        </button>
        <p className="text-sm font-semibold">{LIBRARY_NAME}</p>
      </header>

      <main className="mx-auto max-w-6xl px-4 py-6 sm:px-6 lg:px-8 lg:py-8">
        <Outlet context={{ setUnread }} />
      </main>
    </div>
  )
}
