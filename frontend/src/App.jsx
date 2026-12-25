import { useCallback, useEffect, useMemo, useState } from 'react'
import { apiRequest, createIdempotencyKey } from './api'
import './App.css'
import './Integration.css'

function App() {
  const [session, setSession] = useState(null)
  const [authNotice, setAuthNotice] = useState('')

  const handleUnauthorized = useCallback(() => {
    setSession(null)
    setAuthNotice('Your session has expired. Please log in again.')
  }, [])

  const handleLogin = nextSession => {
    setAuthNotice('')
    setSession(nextSession)
  }

  const handleLogout = () => {
    setSession(null)
    setAuthNotice('You have been logged out.')
  }

  if (!session) {
    return (
      <AuthScreen
        notice={authNotice}
        onLogin={handleLogin}
      />
    )
  }

  return (
    <Dashboard
      key={session.accessToken}
      session={session}
      onLogout={handleLogout}
      onUnauthorized={handleUnauthorized}
    />
  )
}

function AuthScreen({ notice, onLogin }) {
  const [mode, setMode] = useState('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')

  const isRegistering = mode === 'register'

  const selectMode = nextMode => {
    setMode(nextMode)
    setError('')
    setSuccess('')
  }

  const handleSubmit = async event => {
    event.preventDefault()
    setError('')
    setSuccess('')

    if (isRegistering && password.length < 8) {
      setError('Password must be at least 8 characters.')
      return
    }

    setBusy(true)

    try {
      if (isRegistering) {
        const result = await apiRequest('/auth/register', {
          method: 'POST',
          body: { email: email.trim(), password },
        })
        setPassword('')
        setMode('login')
        setSuccess(
          `Account created for ${result.email}. You can now log in.`,
        )
        return
      }

      const result = await apiRequest('/auth/login', {
        method: 'POST',
        body: { email: email.trim(), password },
      })

      if (!result?.accessToken) {
        throw new Error('The login response did not include an access token.')
      }

      onLogin({
        email: email.trim(),
        accessToken: result.accessToken,
        expiresIn: result.expiresIn,
      })
      setPassword('')
    } catch (requestError) {
      setError(requestError.message || 'Unable to complete the request.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="auth-page">
      <section className="auth-card">
        <div className="auth-brand">
          <div className="brand-icon">P</div>
          <div>
            <h1>PayFlow</h1>
            <span>Payment Gateway Simulator</span>
          </div>
        </div>

        <div className="auth-heading">
          <h2>{isRegistering ? 'Create your account' : 'Welcome back'}</h2>
          <p>
            {isRegistering
              ? 'Register to manage your payment simulations.'
              : 'Log in to securely access your payments.'}
          </p>
        </div>

        <div className="auth-tabs" role="tablist" aria-label="Authentication">
          <button
            type="button"
            role="tab"
            aria-selected={!isRegistering}
            className={!isRegistering ? 'selected' : ''}
            onClick={() => selectMode('login')}
          >
            Log in
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={isRegistering}
            className={isRegistering ? 'selected' : ''}
            onClick={() => selectMode('register')}
          >
            Register
          </button>
        </div>

        {notice && (
          <div className="form-message notice-message" role="status">
            {notice}
          </div>
        )}
        {success && (
          <div className="form-message success-message" role="status">
            {success}
          </div>
        )}
        {error && (
          <div className="form-message error-message" role="alert">
            {error}
          </div>
        )}

        <form className="auth-form" onSubmit={handleSubmit}>
          <div className="form-field">
            <label htmlFor="auth-email">Email</label>
            <input
              id="auth-email"
              type="email"
              autoComplete="email"
              maxLength="254"
              value={email}
              onChange={event => setEmail(event.target.value)}
              required
            />
          </div>

          <div className="form-field">
            <label htmlFor="auth-password">Password</label>
            <input
              id="auth-password"
              type="password"
              autoComplete={isRegistering ? 'new-password' : 'current-password'}
              minLength={isRegistering ? 8 : undefined}
              value={password}
              onChange={event => setPassword(event.target.value)}
              required
            />
            {isRegistering && (
              <small>Use at least 8 characters.</small>
            )}
          </div>

          <button className="primary-button auth-submit" disabled={busy}>
            {busy
              ? 'Please wait...'
              : isRegistering
                ? 'Create account'
                : 'Log in'}
          </button>
        </form>
        <p className="auth-security-note">
          Your access token is kept in memory and cleared when you log out.
        </p>
      </section>
    </main>
  )
}

function Dashboard({ session, onLogout, onUnauthorized }) {
  const [payments, setPayments] = useState([])
  const [activePage, setActivePage] = useState('overview')
  const [searchTerm, setSearchTerm] = useState('')
  const [loading, setLoading] = useState(true)
  const [listError, setListError] = useState('')
  const [refreshKey, setRefreshKey] = useState(0)

  const [amount, setAmount] = useState('')
  const [currency, setCurrency] = useState('INR')
  const [idempotencyKey, setIdempotencyKey] = useState('')
  const [creating, setCreating] = useState(false)
  const [formError, setFormError] = useState('')
  const [successMessage, setSuccessMessage] = useState('')

  const [selectedPaymentId, setSelectedPaymentId] = useState(null)
  const [paymentDetails, setPaymentDetails] = useState(null)
  const [attempts, setAttempts] = useState([])
  const [detailLoading, setDetailLoading] = useState(false)
  const [detailError, setDetailError] = useState('')

  const [outcome, setOutcome] = useState('SUCCESS')
  const [failureReason, setFailureReason] = useState('')
  const [operationKey, setOperationKey] = useState('')
  const [operationBusy, setOperationBusy] = useState(false)
  const [operationError, setOperationError] = useState('')
  const [operationMessage, setOperationMessage] = useState('')

  const request = useCallback(
    (path, options = {}) =>
      apiRequest(path, {
        ...options,
        token: session.accessToken,
        onUnauthorized,
      }),
    [onUnauthorized, session.accessToken],
  )

  useEffect(() => {
    let active = true

    request('/payments')
      .then(data => {
        if (!Array.isArray(data)) {
          throw new Error('The payments API returned an unexpected response.')
        }
        if (active) {
          setPayments(data)
          setListError('')
        }
      })
      .catch(requestError => {
        if (active) {
          setListError(requestError.message || 'Unable to load payments.')
        }
      })
      .finally(() => {
        if (active) {
          setLoading(false)
        }
      })

    return () => {
      active = false
    }
  }, [request, refreshKey])

  useEffect(() => {
    if (selectedPaymentId === null) {
      return undefined
    }

    let active = true
    Promise.all([
      request(`/payments/${selectedPaymentId}`),
      request(`/payments/${selectedPaymentId}/attempts`),
    ])
      .then(([payment, history]) => {
        if (active) {
          setPaymentDetails(payment)
          setAttempts(Array.isArray(history?.attempts) ? history.attempts : [])
          setDetailError('')
        }
      })
      .catch(requestError => {
        if (active) {
          setDetailError(
            requestError.message || 'Unable to load payment details.',
          )
        }
      })
      .finally(() => {
        if (active) {
          setDetailLoading(false)
        }
      })

    return () => {
      active = false
    }
  }, [request, refreshKey, selectedPaymentId])

  const refreshPayments = () => {
    setLoading(true)
    setListError('')
    if (selectedPaymentId !== null) {
      setDetailLoading(true)
    }
    setRefreshKey(previous => previous + 1)
  }

  const filteredPayments = useMemo(() => {
    const search = searchTerm.toLowerCase().trim()
    return payments.filter(payment =>
      [
        payment.id,
        payment.amount,
        payment.currency,
        payment.status,
        payment.idempotencyKey ?? '',
      ].some(value => String(value).toLowerCase().includes(search)),
    )
  }, [payments, searchTerm])

  const totalPayments = payments.length
  const successfulPayments = payments.filter(
    payment => payment.status === 'SUCCESS',
  ).length
  const pendingPayments = payments.filter(
    payment => payment.status === 'PENDING',
  ).length
  const failedPayments = payments.filter(
    payment => payment.status === 'FAILED' || payment.status === 'TIMEOUT',
  ).length

  const openPaymentDetails = paymentId => {
    if (selectedPaymentId === paymentId) {
      setRefreshKey(previous => previous + 1)
    }
    setSelectedPaymentId(paymentId)
    setPaymentDetails(null)
    setAttempts([])
    setDetailLoading(true)
    setDetailError('')
    setOperationError('')
    setOperationMessage('')
    setOperationKey('')
    setOutcome('SUCCESS')
    setFailureReason('')
    setActivePage('payments')
  }

  const closePaymentDetails = () => {
    setSelectedPaymentId(null)
    setPaymentDetails(null)
    setAttempts([])
    setDetailError('')
    setOperationKey('')
  }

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

    setCreating(true)
    try {
      const payment = await request('/payments', {
        method: 'POST',
        headers: { 'Idempotency-Key': idempotencyKey.trim() },
        body: { amount, currency },
      })
      setSuccessMessage(`Payment #${payment.id} was created or replayed.`)
      setAmount('')
      setIdempotencyKey('')
      setActivePage('payments')
      refreshPayments()
    } catch (requestError) {
      setFormError(requestError.message || 'Unable to create payment.')
    } finally {
      setCreating(false)
    }
  }

  const handlePaymentOperation = async event => {
    event.preventDefault()
    if (!paymentDetails) {
      return
    }

    const operation =
      paymentDetails.status === 'PENDING' ? 'process' : 'retry'
    const key =
      operationKey ||
      createIdempotencyKey(operation, paymentDetails.id)

    setOperationKey(key)
    setOperationError('')
    setOperationMessage('')
    setOperationBusy(true)

    try {
      const attempt = await request(
        `/payments/${paymentDetails.id}/${operation}`,
        {
          method: 'POST',
          headers: { 'Idempotency-Key': key },
          body: {
            outcome,
            failureReason: failureReason.trim() || null,
          },
        },
      )
      setOperationMessage(
        `Attempt #${attempt.attemptNumber} recorded as ${attempt.status}.`,
      )
      setOperationKey('')
      setFailureReason('')
      refreshPayments()
    } catch (requestError) {
      setOperationError(
        requestError.message || 'Unable to process this payment.',
      )
    } finally {
      setOperationBusy(false)
    }
  }

  const pageTitles = {
    overview: 'Dashboard Overview',
    payments: 'Payment History',
    create: 'Create Payment',
  }
  const navigation = [
    { id: 'overview', label: 'Overview', icon: '◫' },
    { id: 'payments', label: 'Payments', icon: '▤' },
    { id: 'create', label: 'Create Payment', icon: '+' },
  ]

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
            <div className="profile-info">
              <strong>{session.email}</strong>
              <span>Authenticated user</span>
            </div>
            <button className="secondary-button logout-button" onClick={onLogout}>
              Log out
            </button>
          </div>
        </header>

        <div className="page-content">
          {listError && (
            <div className="form-message error-message" role="alert">
              <span>{listError}</span>
              <button className="text-button" onClick={refreshPayments}>
                Try again
              </button>
            </div>
          )}

          {activePage === 'overview' && (
            <>
              <section className="welcome-section">
                <div>
                  <h2>Welcome to PayFlow</h2>
                  <p>Monitor and manage your payment transactions.</p>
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
                  description="Your recorded transactions"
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
                  label="Failed or timed out"
                  value={failedPayments}
                  icon="×"
                  color="red"
                  description="Eligible for retry"
                />
              </section>

              <PaymentTable
                payments={payments.slice(0, 5)}
                loading={loading}
                onSelectPayment={openPaymentDetails}
                onViewAll={() => setActivePage('payments')}
              />
              <div className="notice">
                <span>ⓘ</span>
                <p>
                  Payment data is loaded from your authenticated PayFlow account.
                </p>
              </div>
            </>
          )}

          {activePage === 'payments' && (
            <section className="panel">
              <div className="panel-heading">
                <div>
                  <h2>All Payments</h2>
                  <p>Search and review your recorded transactions.</p>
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
                loading={loading}
                onSelectPayment={openPaymentDetails}
              />
            </section>
          )}

          {activePage === 'create' && (
            <section className="panel create-panel">
              <div className="panel-heading">
                <div>
                  <h2>New Payment</h2>
                  <p>Enter the details of the payment transaction.</p>
                </div>
              </div>
              <form className="payment-form" onSubmit={handleCreatePayment}>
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
                  <label htmlFor="idempotencyKey">Idempotency Key</label>
                  <div className="key-input-row">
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
                    <button
                      className="secondary-button"
                      type="button"
                      onClick={() =>
                        setIdempotencyKey(
                          createIdempotencyKey('create', 'payment'),
                        )
                      }
                    >
                      Generate
                    </button>
                  </div>
                  <small>
                    Reuse the same key only when repeating the same payment
                    request.
                  </small>
                </div>

                {formError && (
                  <div className="form-message error-message" role="alert">
                    {formError}
                  </div>
                )}
                {successMessage && (
                  <div className="form-message success-message" role="status">
                    {successMessage}
                  </div>
                )}
                <button
                  className="primary-button"
                  type="submit"
                  disabled={creating}
                >
                  {creating ? 'Creating payment...' : 'Create Payment'}
                </button>
              </form>
            </section>
          )}

          {activePage === 'payments' && selectedPaymentId !== null && (
            <PaymentDetails
              payment={paymentDetails}
              attempts={attempts}
              loading={detailLoading}
              error={detailError}
              outcome={outcome}
              failureReason={failureReason}
              operationBusy={operationBusy}
              operationError={operationError}
              operationMessage={operationMessage}
              onOutcomeChange={value => {
                setOutcome(value)
                setOperationKey('')
                setOperationError('')
                setOperationMessage('')
              }}
              onFailureReasonChange={value => {
                setFailureReason(value)
                setOperationKey('')
                setOperationError('')
                setOperationMessage('')
              }}
              onOperation={handlePaymentOperation}
              onClose={closePaymentDetails}
            />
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

function PaymentTable({
  payments,
  loading,
  onSelectPayment,
  onViewAll,
}) {
  return (
    <section className="panel">
      <div className="panel-heading">
        <div>
          <h2>{onViewAll ? 'Recent Payments' : 'Payments'}</h2>
          <p>Payment transactions linked to your account.</p>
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
              <th>ACTION</th>
            </tr>
          </thead>
          <tbody>
            {payments.length > 0 ? (
              payments.map(payment => (
                <tr key={payment.id}>
                  <td className="payment-id">#{payment.id}</td>
                  <td className="amount">
                    {formatAmount(payment.amount, payment.currency)}
                  </td>
                  <td>{payment.currency}</td>
                  <td>
                    <StatusBadge status={payment.status} />
                  </td>
                  <td className="idempotency-key">
                    {payment.idempotencyKey || '—'}
                  </td>
                  <td>
                    <button
                      className="text-button"
                      onClick={() => onSelectPayment(payment.id)}
                    >
                      View details
                    </button>
                  </td>
                </tr>
              ))
            ) : (
              <tr>
                <td colSpan="6" className="empty-state">
                  {loading
                    ? 'Loading payments...'
                    : 'No payments to display yet.'}
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </section>
  )
}

function PaymentDetails({
  payment,
  attempts,
  loading,
  error,
  outcome,
  failureReason,
  operationBusy,
  operationError,
  operationMessage,
  onOutcomeChange,
  onFailureReasonChange,
  onOperation,
  onClose,
}) {
  const canProcess = payment?.status === 'PENDING'
  const canRetry = payment?.status === 'FAILED' || payment?.status === 'TIMEOUT'

  return (
    <section className="panel detail-panel">
      <div className="panel-heading">
        <div>
          <h2>Payment Details</h2>
          <p>Inspect this payment and its processing attempts.</p>
        </div>
        <button className="text-button" onClick={onClose}>
          Close
        </button>
      </div>

      {loading && <p className="detail-state">Loading payment details...</p>}
      {error && (
        <div className="form-message error-message detail-message" role="alert">
          {error}
        </div>
      )}

      {payment && !loading && (
        <>
          <dl className="payment-detail-grid">
            <div>
              <dt>Payment ID</dt>
              <dd>#{payment.id}</dd>
            </div>
            <div>
              <dt>Amount</dt>
              <dd>{formatAmount(payment.amount, payment.currency)}</dd>
            </div>
            <div>
              <dt>Currency</dt>
              <dd>{payment.currency}</dd>
            </div>
            <div>
              <dt>Status</dt>
              <dd><StatusBadge status={payment.status} /></dd>
            </div>
            <div className="detail-wide">
              <dt>Idempotency Key</dt>
              <dd className="idempotency-key">{payment.idempotencyKey || '—'}</dd>
            </div>
          </dl>

            {operationError && (
              <div className="form-message error-message detail-message" role="alert">
                {operationError}
              </div>
            )}
            {operationMessage && (
              <div className="form-message success-message detail-message" role="status">
                {operationMessage}
              </div>
            )}

          {(canProcess || canRetry) && (
            <form className="operation-form" onSubmit={onOperation}>
              <h3>{canProcess ? 'Process payment' : 'Retry payment'}</h3>
              <p>
                {canProcess
                  ? 'Choose the simulated processing outcome.'
                  : 'This payment can be retried after a failure or timeout.'}
              </p>
              <div className="operation-fields">
                <div className="form-field">
                  <label htmlFor="payment-outcome">Outcome</label>
                  <select
                    id="payment-outcome"
                    value={outcome}
                    onChange={event => onOutcomeChange(event.target.value)}
                  >
                    <option value="SUCCESS">Success</option>
                    <option value="FAILED">Failed</option>
                    <option value="TIMEOUT">Timeout</option>
                  </select>
                </div>
                {(outcome === 'FAILED' || outcome === 'TIMEOUT') && (
                  <div className="form-field">
                    <label htmlFor="failure-reason">Failure reason</label>
                    <input
                      id="failure-reason"
                      type="text"
                      maxLength="1000"
                      value={failureReason}
                      onChange={event =>
                        onFailureReasonChange(event.target.value)
                      }
                    />
                  </div>
                )}
              </div>
              <button
                className="primary-button"
                type="submit"
                disabled={operationBusy}
              >
                {operationBusy
                  ? `${canProcess ? 'Processing' : 'Retrying'}...`
                  : canProcess
                    ? 'Process payment'
                    : 'Retry payment'}
              </button>
              <small className="operation-note">
                A request idempotency key is generated and reused if this
                request needs to be retried after an error.
              </small>
            </form>
          )}

          <div className="attempt-history">
            <h3>Attempt History</h3>
            {attempts.length === 0 ? (
              <p className="detail-state">No attempts have been recorded.</p>
            ) : (
              <ol className="attempt-list">
                {attempts.map(attempt => (
                  <li key={attempt.id}>
                    <div>
                      <strong>Attempt #{attempt.attemptNumber}</strong>
                      <span>
                        {attempt.createdAt
                          ? new Date(attempt.createdAt).toLocaleString()
                          : 'Time unavailable'}
                      </span>
                    </div>
                    <StatusBadge status={attempt.status} />
                    {attempt.failureReason && (
                      <p>{attempt.failureReason}</p>
                    )}
                  </li>
                ))}
              </ol>
            )}
          </div>
        </>
      )}
    </section>
  )
}

function StatusBadge({ status }) {
  const label = status || 'UNKNOWN'
  return (
    <span className={`status-badge ${label.toLowerCase()}`}>
      <span className="status-dot"></span>
      {label}
    </span>
  )
}

function formatAmount(amount, currency) {
  try {
    return new Intl.NumberFormat('en-IN', {
      style: 'currency',
      currency: currency || 'INR',
      maximumFractionDigits: 2,
    }).format(Number(amount))
  } catch {
    return `${currency || ''} ${Number(amount).toFixed(2)}`.trim()
  }
}

export default App
