import test from 'node:test';
import assert from 'node:assert/strict';
import {
  extractTokens,
  normalizePhrase,
  PH_STARTER_KEYWORDS,
  rankCategories,
} from '../src/utils/smartCategories.js';

const SAMPLE_CATEGORIES = [
  { id: 'cat-bills', name: 'Bills', sort_order: 1 },
  { id: 'cat-grocery', name: 'Grocery', sort_order: 2 },
  { id: 'cat-restaurant', name: 'Restaurant', sort_order: 3 },
  { id: 'cat-transpo', name: 'Transportation', sort_order: 4 },
  { id: 'cat-health', name: 'Healthcare', sort_order: 5 },
  { id: 'cat-subs', name: 'Subscription', sort_order: 6 },
  { id: 'cat-tech', name: 'Technology', sort_order: 7 },
];

test('normalizePhrase and extractTokens normalize text, strip stop words, digits, and short tokens', () => {
  assert.equal(normalizePhrase('   Meralco   Bill   '), 'meralco bill');
  assert.equal(normalizePhrase(null), '');
  assert.equal(normalizePhrase(undefined), '');

  assert.deepEqual(
    extractTokens('Paid for the Jollibee 2026 order with 99 pcs chicken & chicken!'),
    ['jollibee', 'pcs', 'chicken'],
  );
  assert.deepEqual(extractTokens('SM 123 to by'), []);
  assert.ok(PH_STARTER_KEYWORDS.grocery.keywords.includes('puregold'));
  assert.ok(PH_STARTER_KEYWORDS.bills.keywords.includes('meralco'));
});

test('rankCategories respects autoSortEnabled when description is empty or < 2 chars', () => {
  const usageMap = {
    'cat-restaurant': { recent_count: 10, total_count: 30 }, // score 50
    'cat-transpo': { recent_count: 15, total_count: 10 }, // score 40
    'cat-grocery': { recent_count: 2, total_count: 36 }, // score 40 (tie with transpo -> sort_order 2 < 4)
  };

  const manualRes = rankCategories({
    categories: SAMPLE_CATEGORIES,
    description: 'a',
    usageMap,
    keywordStats: [],
    autoSortEnabled: false,
  });
  assert.deepEqual(
    manualRes.orderedCategories.map((c) => c.id),
    SAMPLE_CATEGORIES.map((c) => c.id),
  );
  assert.equal(manualRes.suggestedCategoryId, null);
  assert.equal(manualRes.reason, null);

  const autoRes = rankCategories({
    categories: SAMPLE_CATEGORIES,
    description: '',
    usageMap,
    keywordStats: [],
    autoSortEnabled: true,
  });
  assert.deepEqual(
    autoRes.orderedCategories.slice(0, 4).map((c) => c.id),
    ['cat-restaurant', 'cat-grocery', 'cat-transpo', 'cat-bills'],
  );
  assert.equal(autoRes.suggestedCategoryId, null);
  assert.equal(autoRes.reason, null);
});

test('rankCategories prioritizes personal phrase exact, phrase prefix, and token memory over fallback', () => {
  const keywordStats = [
    { keyword: 'meralco main', keyword_type: 'phrase', category_id: 'cat-bills', hit_count: 8 },
    { keyword: 'meralco', keyword_type: 'token', category_id: 'cat-bills', hit_count: 10 },
    { keyword: 'starbucks', keyword_type: 'phrase', category_id: 'cat-tech', hit_count: 5 },
    { keyword: 'coffee', keyword_type: 'token', category_id: 'cat-restaurant', hit_count: 4 },
  ];

  // Exact phrase memory beats PH fallback (Starbucks mapped to Technology in user's personal memory)
  const exactRes = rankCategories({
    categories: SAMPLE_CATEGORIES,
    description: 'Starbucks',
    keywordStats,
    autoSortEnabled: true,
  });
  assert.equal(exactRes.suggestedCategoryId, 'cat-tech');
  assert.equal(exactRes.reason, 'memory');
  assert.equal(exactRes.orderedCategories[0].id, 'cat-tech');
  assert.ok(exactRes.confidence >= 0.9);

  // Phrase prefix memory ("meral") matches "meralco main"
  const prefixRes = rankCategories({
    categories: SAMPLE_CATEGORIES,
    description: 'meral',
    keywordStats,
    autoSortEnabled: true,
  });
  assert.equal(prefixRes.suggestedCategoryId, 'cat-bills');
  assert.equal(prefixRes.reason, 'memory');

  // Token exact/prefix memory ("iced coff" matches token "coffee")
  const tokenPrefixRes = rankCategories({
    categories: SAMPLE_CATEGORIES,
    description: 'iced coff',
    keywordStats,
    autoSortEnabled: false,
  });
  assert.equal(tokenPrefixRes.suggestedCategoryId, 'cat-restaurant');
  assert.equal(tokenPrefixRes.reason, 'memory');
});

test('rankCategories uses PH starter fallback on cold start and returns null for unknown descriptions', () => {
  const coldJollibee = rankCategories({
    categories: SAMPLE_CATEGORIES,
    description: 'Jollibee Chickenjoy',
    keywordStats: [],
    autoSortEnabled: true,
  });
  assert.equal(coldJollibee.suggestedCategoryId, 'cat-restaurant');
  assert.equal(coldJollibee.reason, 'fallback');

  const coldAngkas = rankCategories({
    categories: SAMPLE_CATEGORIES,
    description: 'Angkas ride',
    keywordStats: [],
    autoSortEnabled: true,
  });
  assert.equal(coldAngkas.suggestedCategoryId, 'cat-transpo');
  assert.equal(coldAngkas.reason, 'fallback');

  const coldMercury = rankCategories({
    categories: SAMPLE_CATEGORIES,
    description: 'Mercury Drug vitamins',
    keywordStats: [],
    autoSortEnabled: true,
  });
  assert.equal(coldMercury.suggestedCategoryId, 'cat-health');
  assert.equal(coldMercury.reason, 'fallback');

  const coldSm = rankCategories({
    categories: SAMPLE_CATEGORIES,
    description: 'SM',
    keywordStats: [],
    autoSortEnabled: true,
  });
  assert.equal(coldSm.suggestedCategoryId, 'cat-grocery');
  assert.equal(coldSm.reason, 'fallback');

  const coldNetflix = rankCategories({
    categories: SAMPLE_CATEGORIES,
    description: 'Netflix',
    keywordStats: [],
    autoSortEnabled: true,
  });
  assert.equal(coldNetflix.suggestedCategoryId, 'cat-subs');
  assert.equal(coldNetflix.reason, 'fallback');

  const unmatched = rankCategories({
    categories: SAMPLE_CATEGORIES,
    description: 'xyzzy qwerty',
    keywordStats: [],
    autoSortEnabled: true,
  });
  assert.equal(unmatched.suggestedCategoryId, null);
  assert.equal(unmatched.reason, null);
  assert.equal(unmatched.confidence, 0);
});
