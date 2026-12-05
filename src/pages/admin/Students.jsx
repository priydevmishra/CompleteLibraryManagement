import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { Search, UserPlus, Users } from 'lucide-react'
import { usersApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { useDebounce } from '../../hooks/useDebounce'
import Avatar from '../../components/ui/Avatar'
import Badge from '../../components/ui/Badge'
import { buttonStyles } from '../../components/ui/Button'
import { PageHeader } from '../../components/ui/Card'
import Pagination from '../../components/ui/Pagination'
import { EmptyState, ErrorState, Loader } from '../../components/ui/States'
import { Table, Td, Th } from '../../components/ui/Table'

export default function Students() {
  const navigate = useNavigate()
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const q = useDebounce(query)

  const users = useAsync(() => usersApi.search({ q, page, size: 15, sortBy: 'name', sortDir: 'asc' }), [q, page])

  return (
    <>
      <PageHeader
        title="Students"
        description="Everyone with a library account."
        actions={
          <Link to="/admin/students/new" className={buttonStyles()}>
            <UserPlus className="size-4" /> Register student
          </Link>
        }
      />

      <div className="relative mb-4 sm:w-80">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-stone-400" />
        <input
          value={query}
          onChange={(e) => {
            setQuery(e.target.value)
            setPage(0)
          }}
          placeholder="Search name, email or mobile"
          className="h-9 w-full rounded-md border border-stone-300 bg-white pr-3 pl-9 text-sm placeholder:text-stone-400 focus:border-stone-500 focus:ring-2 focus:ring-stone-200 focus:outline-none"
        />
      </div>

      <div className="rounded-lg border border-stone-200 bg-white">
        {users.loading && !users.data ? (
          <Loader />
        ) : users.error ? (
          <ErrorState error={users.error} onRetry={users.reload} />
        ) : users.data.content.length === 0 ? (
          <EmptyState icon={Users} title={q ? 'No one matches that search' : 'No students yet'} />
        ) : (
          <Table>
            <thead>
              <tr>
                <Th>Name</Th>
                <Th>Email</Th>
                <Th>Mobile</Th>
                <Th>Status</Th>
              </tr>
            </thead>
            <tbody className={users.loading ? 'opacity-60' : ''}>
              {users.data.content.map((u) => (
                <tr
                  key={u.id}
                  onClick={() => navigate(`/admin/students/${u.id}`)}
                  className="cursor-pointer hover:bg-stone-50"
                >
                  <Td>
                    <div className="flex items-center gap-3">
                      <Avatar name={u.name} src={u.avatar} size="size-8" />
                      <span className="font-medium">{u.name}</span>
                    </div>
                  </Td>
                  <Td className="text-stone-600">{u.email}</Td>
                  <Td className="tabular text-stone-600">{u.mobileNumber || '—'}</Td>
                  <Td>
                    <div className="flex gap-1.5">
                      {u.roles?.includes('ROLE_ADMIN') && <Badge tone="dark">Librarian</Badge>}
                      {u.locked ? <Badge tone="red">Blocked</Badge> : <Badge>Active</Badge>}
                    </div>
                  </Td>
                </tr>
              ))}
            </tbody>
          </Table>
        )}
        <Pagination page={users.data} onChange={setPage} />
      </div>
    </>
  )
}
