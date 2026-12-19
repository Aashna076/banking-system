import test from "node:test";
import assert from "node:assert/strict";
import {
  applyCustomerHistoryError,
  applyCustomerHistorySuccess,
  applyCustomerSearchError,
  applyCustomerSearchSuccess,
  beginCustomerHistoryLoadState,
  beginCustomerSearchState,
  beginSelectCustomerState,
  clearCustomerSearchState,
  createInitialCustomerReportState,
  getDefaultDateRange,
  isCustomerEmailOnlyMatch,
  isPaginatedReportResponse,
  MAX_THRESHOLD_VALUE,
  normalizeReportPageSize,
  validateDateRange,
  validateThresholdInput,
} from "./reports.js";

test("getDefaultDateRange spans 30 inclusive local calendar days", () => {
  const range = getDefaultDateRange(new Date("2026-12-14T10:00:00"));
  assert.equal(range.startDate, "2026-11-15");
  assert.equal(range.endDate, "2026-12-14");
});

test("validateDateRange rejects inverted or oversized ranges and accepts valid ones", () => {
  assert.equal(validateDateRange("2026-12-01", "2026-12-14"), "");
  assert.equal(
    validateDateRange("2026-12-14", "2026-12-01"),
    "Start date must not be after end date."
  );
  assert.equal(
    validateDateRange("", "2026-12-01"),
    "Both start date and end date are required."
  );
  assert.match(
    validateDateRange("2024-01-01", "2026-12-14"),
    /must not exceed 366 days/
  );
});

test("validateThresholdInput allows 0..1000000 integers and rejects invalid values", () => {
  assert.equal(validateThresholdInput("0"), "");
  assert.equal(validateThresholdInput("10"), "");
  assert.equal(validateThresholdInput(String(MAX_THRESHOLD_VALUE)), "");
  assert.match(validateThresholdInput(""), /valid whole number/);
  assert.match(validateThresholdInput("12.5"), /valid whole number/);
  assert.match(validateThresholdInput("-1"), /must be between 0/);
  assert.match(
    validateThresholdInput(String(MAX_THRESHOLD_VALUE + 1)),
    /must be between 0/
  );
});

test("normalizeReportPageSize accepts allowed sizes (10, 20, 50) and falls back cleanly", () => {
  assert.equal(normalizeReportPageSize("10"), 10);
  assert.equal(normalizeReportPageSize(20), 20);
  assert.equal(normalizeReportPageSize("50"), 50);
  assert.equal(normalizeReportPageSize("15"), 10);
  assert.equal(normalizeReportPageSize("invalid", 20), 20);
});

test("isPaginatedReportResponse validates Spring Page structure and rejects bare arrays", () => {
  assert.equal(isPaginatedReportResponse({ content: [], number: 0, totalElements: 0 }), true);
  assert.equal(isPaginatedReportResponse([]), false);
  assert.equal(isPaginatedReportResponse(null), false);
  assert.equal(isPaginatedReportResponse({}), false);
});

test("isCustomerEmailOnlyMatch detects email-only matches accurately", () => {
  const yashikaEmailMatch = {
    customerId: 36,
    fullName: "yashika Garg",
    email: "aashnagarg12@gmail.com",
  };
  const aashnaNameMatch = {
    customerId: 35,
    fullName: "Aashna Garg",
    email: "aashnagarg9896@gmail.com",
  };
  assert.equal(isCustomerEmailOnlyMatch(yashikaEmailMatch, "aashna"), true);
  assert.equal(isCustomerEmailOnlyMatch(aashnaNameMatch, "aashna"), false);
  assert.equal(isCustomerEmailOnlyMatch(aashnaNameMatch, "CUS-35"), false);
  assert.equal(isCustomerEmailOnlyMatch(yashikaEmailMatch, "yashika"), false);
});

test("searching new customer clears previous results, selected customer, and ignores stale responses", () => {
  const yashika = {
    customerId: 37,
    fullName: "yashika dhanda",
    email: "yashikadhanda1110@gmail.com",
  };
  const aashna = {
    customerId: 35,
    fullName: "Aashna Garg",
    email: "aashnagarg9896@gmail.com",
  };

  // Search Yashika, select her, load page 1
  let state = createInitialCustomerReportState(10);
  state = beginCustomerSearchState(state, "Yashika");
  const search1Req = state.searchReqId;
  state = applyCustomerSearchSuccess(state, search1Req, [yashika]);
  assert.equal(state.customerResults.length, 1);

  state = beginSelectCustomerState(state, yashika);
  state = beginCustomerHistoryLoadState(state);
  const yashikaHistoryReq = state.historyReqId;
  state = applyCustomerHistorySuccess(state, yashikaHistoryReq, 1, {
    content: [{ transactionId: 999 }],
    number: 1,
    totalElements: 15,
  });
  assert.equal(state.selectedCustomer.customerId, 37);
  assert.equal(state.historyPageData.content.length, 1);
  assert.equal(state.historyPage, 1);

  // Start another history load for Yashika that stays in flight
  state = beginCustomerHistoryLoadState(state);
  const slowYashikaHistoryReq = state.historyReqId;

  // Now search Aashna: previous results, selected customer, and history MUST be cleared synchronously
  state = beginCustomerSearchState(state, "Aashna");
  const search2Req = state.searchReqId;
  assert.deepEqual(state.customerResults, []);
  assert.equal(state.selectedCustomer, null);
  assert.equal(state.historyPageData, null);
  assert.equal(state.historyPage, 0);

  // Late response from slow Yashika history or older search must be ignored
  state = applyCustomerHistorySuccess(state, slowYashikaHistoryReq, 0, {
    content: [{ transactionId: 888 }],
    number: 0,
    totalElements: 1,
  });
  state = applyCustomerSearchSuccess(state, search1Req, [yashika]);
  state = applyCustomerSearchError(state, search1Req, "Stale failure");
  assert.equal(state.selectedCustomer, null);
  assert.equal(state.historyPageData, null);
  assert.deepEqual(state.customerResults, []);
  assert.equal(state.customerSearchError, "");

  // Valid response for Aashna applies cleanly
  state = applyCustomerSearchSuccess(state, search2Req, [aashna]);
  assert.equal(state.customerResults.length, 1);
  assert.equal(state.customerResults[0].customerId, 35);

  // Selecting Aashna resets historyPage back to 0 and clears stale data
  state = beginSelectCustomerState(state, aashna);
  assert.equal(state.selectedCustomer.customerId, 35);
  assert.equal(state.historyPage, 0);
  assert.equal(state.historyPageData, null);

  // Clear button resets everything cleanly and ignores any late history errors
  state = beginCustomerHistoryLoadState(state);
  const aashnaHistoryReq = state.historyReqId;
  state = clearCustomerSearchState(state);
  state = applyCustomerHistoryError(state, aashnaHistoryReq, "Cancelled");
  assert.equal(state.searchInput, "");
  assert.deepEqual(state.customerResults, []);
  assert.equal(state.selectedCustomer, null);
  assert.equal(state.historyPageData, null);
  assert.equal(state.historyError, "");
  assert.equal(state.hasSearched, false);
});
