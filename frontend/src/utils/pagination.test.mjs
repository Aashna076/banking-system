import test from "node:test";
import assert from "node:assert/strict";
import {
  buildPageNumbers,
  DEFAULT_PAGE_SIZE,
  getPaginationSummary,
} from "./pagination.js";

test("DEFAULT_PAGE_SIZE is 10", () => {
  assert.equal(DEFAULT_PAGE_SIZE, 10);
});

test("buildPageNumbers renders all pages when totalPages <= 7 and ellipsis when larger", () => {
  assert.deepEqual(buildPageNumbers(0, 0), []);
  assert.deepEqual(buildPageNumbers(0, 1), [0]);
  assert.deepEqual(buildPageNumbers(1, 4), [0, 1, 2, 3]);
  assert.deepEqual(buildPageNumbers(0, 10), [0, 1, "...", 9]);
  assert.deepEqual(buildPageNumbers(5, 10), [0, "...", 4, 5, 6, "...", 9]);
  assert.deepEqual(buildPageNumbers(9, 10), [0, "...", 8, 9]);
});

test("getPaginationSummary computes metadata for populated, empty, and out-of-range pages", () => {
  const firstPage = getPaginationSummary({
    content: new Array(10).fill({}),
    number: 0,
    size: 10,
    totalElements: 23,
    totalPages: 3,
    first: true,
    last: false,
  });
  assert.deepEqual(firstPage, {
    currentPage: 0,
    pageSize: 10,
    totalElements: 23,
    totalPages: 3,
    hasPrevious: false,
    hasNext: true,
    startItem: 1,
    endItem: 10,
    isOutOfRange: false,
  });

  const lastPage = getPaginationSummary({
    content: new Array(3).fill({}),
    number: 2,
    size: 10,
    totalElements: 23,
    totalPages: 3,
    first: false,
    last: true,
  });
  assert.equal(lastPage.startItem, 21);
  assert.equal(lastPage.endItem, 23);
  assert.equal(lastPage.hasPrevious, true);
  assert.equal(lastPage.hasNext, false);

  const empty = getPaginationSummary({
    content: [],
    number: 0,
    size: 10,
    totalElements: 0,
    totalPages: 0,
    first: true,
    last: true,
  });
  assert.equal(empty.startItem, 0);
  assert.equal(empty.endItem, 0);
  assert.equal(empty.isOutOfRange, false);

  const outOfRange = getPaginationSummary({
    content: [],
    number: 9,
    size: 10,
    totalElements: 23,
    totalPages: 3,
    first: false,
    last: true,
  });
  assert.equal(outOfRange.isOutOfRange, true);
  assert.equal(outOfRange.hasPrevious, true);
  assert.equal(outOfRange.hasNext, false);
});
