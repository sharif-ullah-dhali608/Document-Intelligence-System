
import './App.css'

function App() {
  return (
    <div className="app">
      <aside className="sidebar">
        <h2>DocuMind AI</h2>

        <nav>
          <a className="active">Dashboard</a>
          <a>Documents</a>
          <a>Upload Files</a>
          <a>Validation</a>
          <a>Search</a>
          <a>Settings</a>
        </nav>
      </aside>

      <main className="main-content">
        <header>
          <div>
            <h1>Dashboard</h1>
            <p>AI-Powered Document Intelligence System</p>
          </div>

          <button>+ Upload Document</button>
        </header>

        <section className="stats">
          <div className="stat-card">
            <span>Total Documents</span>
            <h2>0</h2>
          </div>

          <div className="stat-card">
            <span>Processed</span>
            <h2>0</h2>
          </div>

          <div className="stat-card">
            <span>Processing</span>
            <h2>0</h2>
          </div>

          <div className="stat-card">
            <span>Failed</span>
            <h2>0</h2>
          </div>
        </section>

        <section className="documents">
          <h2>Recent Documents</h2>
          <p>No documents uploaded yet.</p>
        </section>
      </main>
    </div>
  )
}

export default App
