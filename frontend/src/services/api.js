
const API_BASE_URL =
  (import.meta.env.VITE_API_BASE_URL || "http://localhost:8080/api")
    .replace(/\/$/, "");

export class ApiError extends Error {
  constructor(message, status, path = null) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.path = path;
  }
}

export function formatApiError(error, fallbackPath) {
  const status = error?.status ? `HTTP ${error.status}: ` : "";
  const endpoint = error?.path || fallbackPath;
  return `${status}${error?.message || "Request failed"} Endpoint: ${endpoint}`;
}

export function getRequestErrorMessage(error) {
  return error?.message === "Failed to fetch"
    ? "Cannot connect to server. Please check if backend is running."
    : error?.message || "Request failed";
}

export function logoutUser() {
  localStorage.removeItem("token");
  localStorage.removeItem("role");
  localStorage.removeItem("email");
  localStorage.removeItem("customerId");
}

async function apiFetch(path, options = {}) {
  const token = localStorage.getItem("token");
  const isPublicAuthRequest = path.startsWith("/auth/");
  const headers = {
    Accept: "application/json",
    ...(options.body ? { "Content-Type": "application/json" } : {}),
    ...(options.headers || {}),
  };

  if (token && !isPublicAuthRequest) {
    headers.Authorization = `Bearer ${token}`;
  }

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...options,
    headers,
  });

  const data = await response.json().catch(() => ({}));

  if (response.status === 401) {
    logoutUser();
    window.dispatchEvent(new Event("banking:session-expired"));
  }

  if (!response.ok) {
    throw new ApiError(
      data.message ||
        data.error ||
        `The server rejected the request (HTTP ${response.status}).`,
      response.status,
      path
    );
  }

  return data;
}

export async function loginUser(email, password) {
  try {
    return await apiFetch("/auth/login", {
      method: "POST",
      body: JSON.stringify({
        email: email.trim().toLowerCase(),
        password,
      }),
    });
  } catch (error) {
    if (error instanceof ApiError && [401, 403].includes(error.status)) {
      throw new ApiError(
        "Invalid email or password.",
        error.status,
        error.path
      );
    }
    throw error;
  }
}

export async function registerUser(formData) {
  return apiFetch("/auth/register", {
    method: "POST",
    body: JSON.stringify({
      firstName: formData.firstName.trim(),
      lastName: formData.lastName.trim(),
      email: formData.email.trim().toLowerCase(),
      phone: formData.phone.trim(),
      password: formData.password,
    }),
  });
}

export function getCustomerDashboard() {
  return apiFetch("/customer/dashboard");
}

export function getCustomerApplications() {
  return apiFetch("/customer/applications");
}

export function submitAccountApplication(accountType) {
  return apiFetch("/customer/applications", {
    method: "POST",
    body: JSON.stringify({ accountType }),
  });
}

export function getCustomerTransactions(page = 0, size = 20, filters = {}) {
  const params = new URLSearchParams({ page, size });
  if (filters.type && filters.type !== "ALL") {
    params.set("type", filters.type);
  }
  if (filters.status && filters.status !== "ALL") {
    params.set("status", filters.status);
  }
  if (filters.reference?.trim()) {
    params.set("reference", filters.reference.trim());
  }
  return apiFetch(`/customer/transactions?${params.toString()}`);
}

export function depositToAccount(accountId, idempotencyKey, amount) {
  return apiFetch("/customer/transactions/deposit", {
    method: "POST",
    body: JSON.stringify({
      accountId,
      idempotencyKey,
      amount,
    }),
  });
}

export function withdrawFromAccount(accountId, idempotencyKey, amount) {
  return apiFetch("/customer/transactions/withdraw", {
    method: "POST",
    body: JSON.stringify({
      accountId,
      idempotencyKey,
      amount,
    }),
  });
}

export function transferToAccount(
  fromAccountId,
  toAccountNumber,
  idempotencyKey,
  amount
) {
  return apiFetch("/customer/transactions/transfer", {
    method: "POST",
    body: JSON.stringify({
      fromAccountId,
      toAccountNumber,
      idempotencyKey,
      amount,
    }),
  });
}

export function getAdminDashboard() {
  return apiFetch("/admin/dashboard");
}

export function getAdminCustomers() {
  return apiFetch("/admin/customers");
}

export function getAdminAccounts() {
  return apiFetch("/admin/accounts");
}

export function getAdminTransactions() {
  return apiFetch("/admin/transactions");
}

export function getPendingApplications() {
  return apiFetch("/admin/applications/pending");
}

export function approveApplication(applicationId) {
  return apiFetch(`/admin/applications/${applicationId}/approve`, {
    method: "PATCH",
  });
}

export function rejectApplication(applicationId, reason) {
  return apiFetch(`/admin/applications/${applicationId}/reject`, {
    method: "PATCH",
    body: JSON.stringify({ reason }),
  });
}

export function getBenchmarks() {
  return apiFetch("/simulation/benchmarks");
}

export function runBenchmark(totalTransactions = 100, workerThreads = 10) {
  return apiFetch(
    `/simulation/run?totalTransactions=${totalTransactions}&workerThreads=${workerThreads}`,
    { method: "POST" }
  );
}
