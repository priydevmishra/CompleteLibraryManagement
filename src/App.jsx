import { useEffect } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import AppLayout from './components/layout/AppLayout'
import { GuestOnly, RequireAuth, homeFor } from './components/layout/Guards'
import { useAuth } from './context/AuthContext'
import { LIBRARY_NAME } from './utils/config'

import Login from './pages/auth/Login'
import ForgotPassword from './pages/auth/ForgotPassword'
import ChangePassword from './pages/auth/ChangePassword'

import StudentDashboard from './pages/student/StudentDashboard'
import Catalogue from './pages/student/Catalogue'
import BookDetails from './pages/student/BookDetails'
import MyBooks from './pages/student/MyBooks'
import Dues from './pages/student/Dues'

import AdminDashboard from './pages/admin/AdminDashboard'
import Circulation from './pages/admin/Circulation'
import ManageBooks from './pages/admin/ManageBooks'
import Categories from './pages/admin/Categories'
import Students from './pages/admin/Students'
import RegisterStudent from './pages/admin/RegisterStudent'
import StudentDetail from './pages/admin/StudentDetail'
import Staff from './pages/admin/Staff'

import Notifications from './pages/common/Notifications'
import Profile from './pages/common/Profile'

function CatchAll() {
  const { session } = useAuth()
  return <Navigate to={homeFor(session)} replace />
}

export default function App() {
  useEffect(() => {
    document.title = LIBRARY_NAME
  }, [])

  return (
    <Routes>
      <Route path="/login" element={<GuestOnly><Login /></GuestOnly>} />
      <Route path="/forgot-password" element={<GuestOnly><ForgotPassword /></GuestOnly>} />
      <Route path="/change-password" element={<RequireAuth allowPendingPassword><ChangePassword /></RequireAuth>} />

      <Route element={<RequireAuth role="student"><AppLayout /></RequireAuth>}>
        <Route index element={<StudentDashboard />} />
        <Route path="books" element={<Catalogue />} />
        <Route path="books/:id" element={<BookDetails />} />
        <Route path="my-books" element={<MyBooks />} />
        <Route path="dues" element={<Dues />} />
        <Route path="notifications" element={<Notifications />} />
        <Route path="profile" element={<Profile />} />
      </Route>

      <Route path="/admin" element={<RequireAuth role="admin"><AppLayout /></RequireAuth>}>
        <Route index element={<AdminDashboard />} />
        <Route path="circulation" element={<Circulation />} />
        <Route path="books" element={<ManageBooks />} />
        <Route path="categories" element={<Categories />} />
        <Route path="students" element={<Students />} />
        <Route path="students/new" element={<RegisterStudent />} />
        <Route path="students/:id" element={<StudentDetail />} />
        <Route path="staff" element={<Staff />} />
        <Route path="notifications" element={<Notifications />} />
        <Route path="profile" element={<Profile />} />
      </Route>

      <Route path="*" element={<CatchAll />} />
    </Routes>
  )
}
