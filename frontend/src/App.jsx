
import { useEffect, useMemo, useState } from 'react'
import './App.css'

const API_URL = 'http://localhost:8080/api/payments'

function App() {
  const [payments, setPayments] = useState([])
  const [activePage, setActivePage] = useState('overview')
  const [searchTerm, setSearchTerm] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [refreshKey, setRefreshKey] = useState(0)

  const [amount, setAmount] = useState('')
  const [currency, setCurrency] = useState('INR')
  const [idempotencyKey, setIdempotencyKey] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [formError, setFormError] = useState('')
  const [successMessage, setSuccessMessage] = useState('')

  useEffect(() => {
    const fetchPayments = async () => {
      try {
        setLoading(true)
        setError('')

        const response = await fetch(API_URL)

        if (!response.ok) {
          throw new Error(`API request failed: ${response.status}`)
        }

        const data = await response.json()

        if (!Array.isArray(data)) {
          throw new Error('Unexpected API response format.')
        }

        setPayments(data)
      } catch (err) {
        setError(err.message || 'Unable to load payments.')
      } finally {
        setLoading(false)
      }
    }

    fetchPayments()
  }, [refreshKey])

  const handleCreatePayment = async event => {
    event.preventDefault()

    setFormError('')
    setSuccessMessage('')

    if (!amount || Number(amount) <= 0) {
      setFormError('Enter an amount greater than zero.')
      return
    }

    if (!/^[A-Z]{3}$/.test(currency)) {
      setFormError('Currency must contain exactly 3 uppercase letters.')
      return
    }

    if (!idempotencyKey.trim()) {
      setFormError('Idempotency Key is required.')
      return
    }

    if (idempotencyKey.trim().length > 255) {
      setFormError('Idempotency Key cannot exceed 255 characters.')
      return
    }

    try {
      setSubmitting(true)

      const response = await fetch(API_URL, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': idempotencyKey.trim(),
        },
        body: JSON.stringify({
          amount: amount,
          currency: currency,
        }),
      })

      const responseText = await response.text()

      let result = null

      try {
        result = responseText ? JSON.parse(responseText) : null
      } catch {
        result = responseText
      }

      if (!response.ok) {
        let message = `Request failed with status ${response.status}.`

        if (response.status === 409) {
          message =
            'Conflict: this Idempotency Key was already used with different payment details.'
        } else if (typeof result === 'string' && result) {
          message = result
        } else if (result && typeof result === 'object') {
          message =
            result.message ||
            result.error ||
            result.detail ||
            message
        }

        throw new Error(message)
      }

      setSuccessMessage(
        `Payment request successful. Payment ID: ${result?.id ?? 'Created'}.`
      )

      setAmount('')
      setIdempotencyKey('')
      setRefreshKey(previous => previous + 1)
    } catch (err) {
      setFormError(err.message || 'Unable to create payment.')
    } finally {
      setSubmitting(false)
    }
  }

  const totalPayments = payments.length

  const successfulPayments = payments.filter(
    payment => payment.status === 'SUCCESS'
  ).length

  const pendingPayments = payments.filter(
    payment => payment.status === 'PENDING'
  ).length

  const failedPayments = payments.filter(
    payment => payment.status === 'FAILED'
  ).length

  const filteredPayments = useMemo(() => {
    const search = searchTerm.toLowerCase().trim()

    return payments.filter(payment =>
      [
        payment.id,
        payment.amount,
        payment.status,
        payment.idempotencyKey ?? '',
      ].some(value => String(value).toLowerCase().includes(search))
    )
  }, [payments, searchTerm])

  const formatAmount = amount =>
    new Intl.NumberFormat('en-IN', {
      style: 'currency',
      currency: 'INR',
      maximumFractionDigits: 2,
    }).format(amount)

  const navigation = [
    { id: 'overview', label: 'Overview', icon: '◫' },
    { id: 'payments', label: 'Payments', icon: '▤' },
    { id: 'create', label: 'Create Payment', icon: '+' },
  ]

  const pageTitles = {
    overview: 'Dashboard Overview',
    payments: 'Payment History',
    create: 'Create Payment',
  }

  return (
    <div className="app-layout">
      <aside className="sidebar">
        <div className="brand">
          <div className="brand-icon">P</div>
          <div>
            <h2>PayFlow</h2>
            <span>Payment Gateway</span>
          </div>
        </div>

        <div className="nav-section">
          <p className="nav-heading">MAIN MENU</p>

          {navigation.map(item => (
            <button
              key={item.id}
              className={`nav-item ${activePage === item.id ? 'active' : ''}`}
              onClick={() => setActivePage(item.id)}
            >
              <span className="nav-icon">{item.icon}</span>
              {item.label}
            </button>
          ))}
        </div>

        <div className="sidebar-bottom">
          <div className="environment-card">
            <span className="environment-dot"></span>
            <div>
              <strong>Development</strong>
              <span>Local environment</span>
            </div>
          </div>
          <p className="sidebar-footer">Payment Gateway Simulator</p>
        </div>
      </aside>

      <main className="main-content">
        <header className="topbar">
          <div>
            <p className="breadcrumb">
              PAYFLOW / {activePage.toUpperCase()}
            </p>
            <h1>{pageTitles[activePage]}</h1>
          </div>

          <div className="profile">
            <div className="profile-avatar">PG</div>
            <div className="profile-info">
              <strong>Administrator</strong>
              <span>Project Dashboard</span>
            </div>
          </div>
        </header>

        <div className="page-content">
          {loading ? (
            <section className="panel">
              <p>Loading payment records...</p>
            </section>
          ) : error ? (
            <section className="panel">
              <h2>Unable to load payments</h2>
              <p>{error}</p>
              <button
                className="primary-button"
                onClick={() => setRefreshKey(previous => previous + 1)}
              >
                Try Again
              </button>
            </section>
          ) : (
            <>
              {activePage === 'overview' && (
                <>
                  <section className="welcome-section">
                    <div>
                      <h2>Welcome to PayFlow</h2>
                      <p>
                        Monitor and manage your payment transactions.
                      </p>
                    </div>
                    <button
                      className="primary-button"
                      onClick={() => setActivePage('create')}
                    >
                      <span>+</span> Create Payment
                    </button>
                  </section>

                  <section className="stats-grid">
                    <StatCard
                      label="Total Payments"
                      value={totalPayments}
                      icon="▤"
                      color="purple"
                      description="All recorded transactions"
                    />
                    <StatCard
                      label="Successful"
                      value={successfulPayments}
                      icon="✓"
                      color="green"
                      description="Completed payments"
                    />
                    <StatCard
                      label="Pending"
                      value={pendingPayments}
                      icon="◷"
                      color="orange"
                      description="Awaiting processing"
                    />
                    <StatCard
                      label="Failed"
                      value={failedPayments}
                      icon="×"
                      color="red"
                      description="Unsuccessful payments"
                    />
                  </section>

                  <PaymentTable
                    payments={payments.slice(0, 5)}
                    formatAmount={formatAmount}
                    onViewAll={() => setActivePage('payments')}
                  />

                  <div className="notice">
                    <span>ⓘ</span>
                    <p>
                      Live database records are displayed through the
                      Spring Boot API.
                    </p>
                  </div>
                </>
              )}

              {activePage === 'payments' && (
                <section className="panel">
                  <div className="panel-heading">
                    <div>
                      <h2>All Payments</h2>
                      <p>Search and review recorded transactions.</p>
                    </div>
                    <span className="record-count">
                      {filteredPayments.length} records
                    </span>
                  </div>

                  <div className="search-box">
                    <span>⌕</span>
                    <input
                      type="search"
                      placeholder="Search by payment ID, amount, status or key..."
                      value={searchTerm}
                      onChange={event => setSearchTerm(event.target.value)}
                    />
                  </div>

                  <PaymentTable
                    payments={filteredPayments}
                    formatAmount={formatAmount}
                  />
                </section>
              )}

              {activePage === 'create' && (
                <section className="panel create-panel">
                  <div className="panel-heading">
                    <div>
                      <h2>New Payment</h2>
                      <p>
                        Enter the details of the payment transaction.
                      </p>
                    </div>
                  </div>

                  <form
                    className="payment-form"
                    onSubmit={handleCreatePayment}
                  >
                    <div className="form-field">
                      <label htmlFor="amount">Payment Amount</label>
                      <input
                        id="amount"
                        type="number"
                        min="0.01"
                        step="0.01"
                        placeholder="Enter amount"
                        value={amount}
                        onChange={event => setAmount(event.target.value)}
                        required
                      />
                    </div>

                    <div className="form-field">
                      <label htmlFor="currency">Currency</label>
                      <input
                        id="currency"
                        type="text"
                        maxLength="3"
                        value={currency}
                        onChange={event =>
                          setCurrency(event.target.value.toUpperCase())
                        }
                        required
                      />
                    </div>

                    <div className="form-field">
                      <label htmlFor="idempotencyKey">
                        Idempotency Key
                      </label>
                      <input
                        id="idempotencyKey"
                        type="text"
                        maxLength="255"
                        placeholder="Example: PAY-2026-001"
                        value={idempotencyKey}
                        onChange={event =>
                          setIdempotencyKey(event.target.value)
                        }
                        required
                      />
                      <small>
                        Use the same key when retrying the same payment
                        request.
                      </small>
                    </div>

                    {formError && (
                      <div className="form-message error-message">
                        {formError}
                      </div>
                    )}

                    {successMessage && (
                      <div className="form-message success-message">
                        {successMessage}
                      </div>
                    )}

                    <button
                      className="primary-button"
                      type="submit"
                      disabled={submitting}
                    >
                      {submitting ? 'Creating Payment...' : 'Create Payment'}
                    </button>
                  </form>
                </section>
              )}
            </>
          )}
        </div>

        <footer className="main-footer">
          <span>PayFlow · Payment Gateway Simulator</span>
          <span>Frontend Development</span>
        </footer>
      </main>
    </div>
  )
}

function StatCard({ label, value, icon, color, description }) {
  return (
    <article className="stat-card">
      <div className="stat-card-top">
        <span className="stat-label">{label}</span>
        <div className={`stat-icon ${color}`}>{icon}</div>
      </div>
      <strong className="stat-value">{value}</strong>
      <span className="stat-description">{description}</span>
    </article>
  )
}

function PaymentTable({ payments, formatAmount, onViewAll }) {
  return (
    <section className="panel">
      <div className="panel-heading">
        <div>
          <h2>Recent Payments</h2>
          <p>Latest payment transactions</p>
        </div>
        {onViewAll && (
          <button className="text-button" onClick={onViewAll}>
            View all →
          </button>
        )}
      </div>

      <div className="table-wrapper">
        <table className="payments-table">
          <thead>
            <tr>
              <th>PAYMENT ID</th>
              <th>AMOUNT</th>
              <th>CURRENCY</th>
              <th>STATUS</th>
              <th>IDEMPOTENCY KEY</th>
            </tr>
          </thead>
          <tbody>
            {payments.length > 0 ? (
              payments.map(payment => (
                <tr key={payment.id}>
                  <td className="payment-id">#{payment.id}</td>
                  <td className="amount">
                    {formatAmount(payment.amount)}
                  </td>
                  <td>{payment.currency}</td>
                  <td>
                    <StatusBadge status={payment.status} />
                  </td>
                  <td className="idempotency-key">
                    {payment.idempotencyKey || '—'}
                  </td>
                </tr>
              ))
            ) : (
              <tr>
                <td colSpan="5" className="empty-state">
                  No matching payments found.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </section>
  )
}

function StatusBadge({ status }) {
  return (
    <span className={`status-badge ${status.toLowerCase()}`}>
      <span className="status-dot"></span>
      {status}
    </span>
  )
}

export default App
