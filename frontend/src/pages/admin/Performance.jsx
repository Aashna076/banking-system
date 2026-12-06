import { useEffect, useState } from "react";
import { ChartNoAxesCombined, Clock, CheckCircle, XCircle, Zap, Cpu, Activity, TrendingUp } from "lucide-react";
import { formatApiError, getBenchmarks, runBenchmark } from "../../services/api";

function Performance() {
  const [benchmarks, setBenchmarks] = useState([]);
  const [loading, setLoading] = useState(true);
  const [running, setRunning] = useState(false);
  const [error, setError] = useState("");
  const [historyError, setHistoryError] = useState("");
  const [message, setMessage] = useState("");
  const [workerThreads, setWorkerThreads] = useState(10);
  const [totalTransactions, setTotalTransactions] = useState(100);

  const loadBenchmarks = async () => {
    setLoading(true);
    setHistoryError("");
    try {
      setBenchmarks(await getBenchmarks());
    } catch (err) {
      setHistoryError(formatApiError(err, "/simulation/benchmarks"));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    let cancelled = false;

    getBenchmarks()
      .then((data) => {
        if (!cancelled) {
          setBenchmarks(data);
          setHistoryError("");
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setHistoryError(formatApiError(err, "/simulation/benchmarks"));
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, []);

  const handleRun = async () => {
    const transactionCount = Number(totalTransactions);
    const workerCount = Number(workerThreads);
    if (!Number.isInteger(transactionCount) || transactionCount < 1) {
      setError("Enter a positive whole number of transactions.");
      return;
    }
    if (![1, 5, 10, 20].includes(workerCount)) {
      setError("Choose 1, 5, 10, or 20 worker threads.");
      return;
    }
    if (!window.confirm(
      "Benchmark execution resets balances in banking_system_benchmark " +
      "to its fixture baseline. Continue only after the benchmark schema, " +
      "two synthetic accounts, baselines, and dedicated credentials are verified."
    )) {
      return;
    }

    setRunning(true);
    setError("");
    setMessage("");
    try {
      await runBenchmark(transactionCount, workerCount);
      setMessage("Benchmark completed and saved.");
      await loadBenchmarks();
    } catch (err) {
      setError(formatApiError(err, "/simulation/run"));
    } finally {
      setRunning(false);
    }
  };

  const bestBenchmark = benchmarks.reduce(
    (best, current) =>
      !best || current.transactionsPerSecond > best.transactionsPerSecond
        ? current
        : best,
    null
  );
  const totalSimulations = benchmarks.reduce(
    (total, item) => total + Number(item.totalTransactions || 0),
    0
  );
  const formatTime = (milliseconds) => `${(milliseconds / 1000).toFixed(2)} sec`;
  const historyValue = (value) => (
    loading ? "Loading..." : historyError ? "Unavailable" : value
  );

  return (
    <div className="performance-page">
      <header className="performance-page-header"><div><h1>System Performance</h1><p>Monitor multi-threaded transaction processing benchmarks.</p></div><div className="performance-page-icon"><ChartNoAxesCombined size={25} /></div></header>
      {message && <div className="customer-alert success">{message}</div>}
      {error && <div className="customer-alert error">{error}</div>}

      <section className="performance-stats">
        <div className="performance-stat-card"><Zap size={23} /><div><span>Best Throughput</span><strong>{historyValue(bestBenchmark ? `${bestBenchmark.transactionsPerSecond.toFixed(2)} TPS` : "No saved data")}</strong></div></div>
        <div className="performance-stat-card"><Cpu size={23} /><div><span>Best Worker Configuration</span><strong>{historyValue(bestBenchmark ? `${bestBenchmark.workerThreads} Workers` : "No saved data")}</strong></div></div>
        <div className="performance-stat-card"><Activity size={23} /><div><span>Total Simulated Transactions</span><strong>{historyValue(totalSimulations.toLocaleString("en-IN"))}</strong></div></div>
      </section>

      {bestBenchmark && (
        <section className="performance-highlight"><div className="performance-highlight-icon"><TrendingUp size={25} /></div><div><span>Best Performing Configuration</span><h2>{bestBenchmark.workerThreads} Worker Threads</h2><p>Achieved {bestBenchmark.transactionsPerSecond.toFixed(2)} transactions per second while processing {bestBenchmark.totalTransactions.toLocaleString("en-IN")} transactions.</p></div></section>
      )}

      <section className="admin-panel benchmark-panel">
        <div className="benchmark-heading"><div><h3>Run Benchmark</h3><p>Runs only after explicit confirmation; execution resets benchmark-database balances to their fixture baseline.</p></div></div>
        <div className="customer-form">
          <label>Transactions<input type="number" min="1" step="1" value={totalTransactions} onChange={(event) => setTotalTransactions(event.target.value)} /></label>
          <label>Worker Threads<select value={workerThreads} onChange={(event) => setWorkerThreads(event.target.value)}><option value={1}>1</option><option value={5}>5</option><option value={10}>10</option><option value={20}>20</option></select></label>
          <button type="button" disabled={running} onClick={handleRun}>{running ? "Running..." : "Run Benchmark"}</button>
        </div>
      </section>

      <section className="admin-panel benchmark-panel">
        <div className="benchmark-heading"><div><h3>Benchmark History</h3><p>Performance across saved worker configurations.</p></div></div>
        {loading ? <p>Loading benchmarks...</p> : historyError ? (
          <p className="customer-transaction-error" role="alert">
            Benchmark history is unavailable: {historyError}
          </p>
        ) : (
          <div className="benchmark-list">
            {benchmarks.map((item) => (
              <article className="benchmark-card" key={item.id}>
                <div className="benchmark-card-header"><div><h4>{item.workerThreads} Worker Threads</h4><span>{item.totalTransactions.toLocaleString("en-IN")} Transactions</span></div>{bestBenchmark?.id === item.id && <span className="best-benchmark-badge">BEST PERFORMANCE</span>}</div>
                <div className="benchmark-progress-track"><div className="benchmark-progress-fill" style={{ width: bestBenchmark ? `${(item.transactionsPerSecond / bestBenchmark.transactionsPerSecond) * 100}%` : "0%" }} /></div>
                <div className="benchmark-metrics"><div><Zap size={16} /><span>Throughput</span><strong>{item.transactionsPerSecond.toFixed(2)} TPS</strong></div><div><Clock size={16} /><span>Execution Time</span><strong>{formatTime(item.totalTimeMillis)}</strong></div><div><CheckCircle size={16} /><span>Successful</span><strong>{item.successfulTransactions.toLocaleString("en-IN")}</strong></div><div><XCircle size={16} /><span>Failed</span><strong>{item.failedTransactions.toLocaleString("en-IN")}</strong></div></div>
              </article>
            ))}
            {benchmarks.length === 0 && <p>No benchmark history available.</p>}
          </div>
        )}
      </section>
    </div>
  );
}

export default Performance;
