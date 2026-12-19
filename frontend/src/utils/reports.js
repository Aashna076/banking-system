export const MAX_THRESHOLD_VALUE = 1000000;
export const MAX_DAILY_RANGE_DAYS = 366;
export const REPORT_PAGE_SIZE_OPTIONS = [10, 20, 50];

export function normalizeReportPageSize(value, fallback = 10) {
  const numeric = Number(value);
  return REPORT_PAGE_SIZE_OPTIONS.includes(numeric) ? numeric : fallback;
}

export function toLocalIsoDate(date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

export function getDefaultDateRange(referenceDate = new Date()) {
  const end = new Date(referenceDate);
  const start = new Date(end);
  start.setDate(end.getDate() - 29);
  return {
    startDate: toLocalIsoDate(start),
    endDate: toLocalIsoDate(end),
  };
}

export function validateDateRange(startDate, endDate) {
  if (!startDate || !endDate) {
    return "Both start date and end date are required.";
  }
  const start = new Date(`${startDate}T00:00:00`);
  const end = new Date(`${endDate}T00:00:00`);
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) {
    return "Please enter valid dates in YYYY-MM-DD format.";
  }
  if (start > end) {
    return "Start date must not be after end date.";
  }
  const diffDays = Math.round((end - start) / (1000 * 60 * 60 * 24));
  if (diffDays > MAX_DAILY_RANGE_DAYS) {
    return `Date range must not exceed ${MAX_DAILY_RANGE_DAYS} days.`;
  }
  return "";
}

export function validateThresholdInput(rawValue) {
  const trimmed = String(rawValue ?? "").trim();
  if (!trimmed || !/^-?\d+$/.test(trimmed)) {
    return "Enter a valid whole number for threshold N.";
  }
  const parsed = Number(trimmed);
  if (
    !Number.isSafeInteger(parsed) ||
    parsed < 0 ||
    parsed > MAX_THRESHOLD_VALUE
  ) {
    return `Threshold N must be between 0 and ${MAX_THRESHOLD_VALUE.toLocaleString("en-IN")}.`;
  }
  return "";
}

export function isPaginatedReportResponse(data) {
  return Boolean(data && typeof data === "object" && Array.isArray(data.content));
}

export function isCustomerEmailOnlyMatch(customer, query) {
  const normalizedQuery = String(query ?? "").trim().toLowerCase();
  if (!normalizedQuery || !customer) {
    return false;
  }
  const fullName = String(customer.fullName ?? "").toLowerCase();
  const idStr = String(customer.customerId ?? "");
  const formattedId = `cus-${idStr}`;
  const matchesIdentity =
    fullName.includes(normalizedQuery) ||
    idStr === normalizedQuery ||
    formattedId.includes(normalizedQuery);
  const email = String(customer.email ?? "").toLowerCase();
  return !matchesIdentity && email.includes(normalizedQuery);
}

export function createInitialCustomerReportState(defaultPageSize = 10) {
  return {
    searchInput: "",
    appliedSearchQuery: "",
    searchReqId: 0,
    historyReqId: 0,
    customerResults: [],
    customerSearchLoading: false,
    customerSearchError: "",
    hasSearched: false,
    selectedCustomer: null,
    historyTypeFilter: "ALL",
    historyStatusFilter: "ALL",
    historyReferenceInput: "",
    historyAppliedReference: "",
    historySortDir: "DESC",
    historyPageSize: defaultPageSize,
    historyPage: 0,
    historyPageData: null,
    historyLoading: false,
    historyError: "",
  };
}

export function beginCustomerSearchState(state, query) {
  return {
    ...state,
    searchInput: query,
    appliedSearchQuery: String(query ?? "").trim(),
    searchReqId: state.searchReqId + 1,
    // Invalidate any in-flight history fetch for the previously selected customer
    historyReqId: state.historyReqId + 1,
    customerResults: [],
    customerSearchLoading: true,
    customerSearchError: "",
    selectedCustomer: null,
    historyTypeFilter: "ALL",
    historyStatusFilter: "ALL",
    historyReferenceInput: "",
    historyAppliedReference: "",
    historySortDir: "DESC",
    historyPage: 0,
    historyPageData: null,
    historyLoading: false,
    historyError: "",
  };
}

export function applyCustomerSearchSuccess(state, reqId, results) {
  if (reqId !== state.searchReqId) {
    return state;
  }
  return {
    ...state,
    customerResults: Array.isArray(results) ? results : [],
    customerSearchLoading: false,
    customerSearchError: "",
    hasSearched: true,
  };
}

export function applyCustomerSearchError(state, reqId, errorMessage) {
  if (reqId !== state.searchReqId) {
    return state;
  }
  return {
    ...state,
    customerResults: [],
    customerSearchLoading: false,
    customerSearchError: errorMessage,
    hasSearched: true,
  };
}

export function clearCustomerSearchState(state) {
  return {
    ...state,
    searchInput: "",
    appliedSearchQuery: "",
    searchReqId: state.searchReqId + 1,
    historyReqId: state.historyReqId + 1,
    customerResults: [],
    customerSearchLoading: false,
    customerSearchError: "",
    hasSearched: false,
    selectedCustomer: null,
    historyTypeFilter: "ALL",
    historyStatusFilter: "ALL",
    historyReferenceInput: "",
    historyAppliedReference: "",
    historySortDir: "DESC",
    historyPage: 0,
    historyPageData: null,
    historyLoading: false,
    historyError: "",
  };
}

export function beginSelectCustomerState(state, customer) {
  return {
    ...state,
    selectedCustomer: customer,
    historyTypeFilter: "ALL",
    historyStatusFilter: "ALL",
    historyReferenceInput: "",
    historyAppliedReference: "",
    historySortDir: "DESC",
    historyPage: 0,
    historyPageData: null,
    historyError: "",
  };
}

export function beginCustomerHistoryLoadState(state) {
  return {
    ...state,
    historyReqId: state.historyReqId + 1,
    historyLoading: true,
    historyError: "",
  };
}

export function applyCustomerHistorySuccess(state, reqId, page, pageData) {
  if (reqId !== state.historyReqId) {
    return state;
  }
  return {
    ...state,
    historyPageData: pageData,
    historyPage: Math.max(0, page),
    historyLoading: false,
    historyError: "",
  };
}

export function applyCustomerHistoryError(state, reqId, errorMessage) {
  if (reqId !== state.historyReqId) {
    return state;
  }
  return {
    ...state,
    historyPageData: null,
    historyLoading: false,
    historyError: errorMessage,
  };
}
