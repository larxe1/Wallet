const STOP_WORDS = new Set([
  'the',
  'for',
  'and',
  'with',
  'from',
  'paid',
  'payment',
  'buy',
  'bought',
  'order',
]);

/**
 * Normalizes an expense description into a lowercase, trimmed, single-spaced phrase.
 */
export function normalizePhrase(text) {
  return String(text || '')
    .trim()
    .toLowerCase()
    .replace(/\s+/g, ' ');
}

/**
 * Extracts distinct significant tokens from text:
 * - split on [^a-z0-9]+
 * - length >= 3
 * - not all digits
 * - excludes common stop words
 */
export function extractTokens(text) {
  const norm = normalizePhrase(text);
  if (!norm) return [];
  const raw = norm.split(/[^a-z0-9]+/);
  const seen = new Set();
  const tokens = [];
  for (const tok of raw) {
    if (tok.length < 3) continue;
    if (/^\d+$/.test(tok)) continue;
    if (STOP_WORDS.has(tok)) continue;
    if (seen.has(tok)) continue;
    seen.add(tok);
    tokens.push(tok);
  }
  return tokens;
}

/**
 * PH-aware starter keyword dictionary keyed by canonical category group.
 * Each group lists matching category name aliases and common PH merchant/item keywords.
 */
export const PH_STARTER_KEYWORDS = {
  grocery: {
    aliases: ['grocery', 'groceries', 'supermarket', 'market'],
    keywords: [
      'sm',
      'sm supermarket',
      'sm hypermarket',
      'savemore',
      'puregold',
      'robinsons',
      'robinsons supermarket',
      'landers',
      'snr',
      's&r',
      'waltermart',
      'alfamart',
      'allday',
      'shopwise',
      'rustans',
      'marketplace',
      'palengke',
      'grocery',
      'groceries',
      'supermarket',
      'rice',
      'bigas',
      'eggs',
      'meat',
      'chicken',
      'pork',
      'fish',
      'veggies',
      'vegetables',
      'fruits',
      'milk',
      'bread',
      'snacks',
      'water refill',
      'dali',
      'osave',
    ],
  },
  restaurant: {
    aliases: ['restaurant', 'dining', 'food', 'food & dining', 'eating out', 'coffee', 'cafe'],
    keywords: [
      'jollibee',
      'mcdo',
      'mcdonalds',
      'kfc',
      'chowking',
      'mang inasal',
      'inasal',
      'greenwich',
      'shakeys',
      'pizza hut',
      'yellow cab',
      'burger king',
      'wendys',
      'popeyes',
      'bonchon',
      'tokyo tokyo',
      'maxs',
      'aristocrat',
      'starbucks',
      'pickup coffee',
      'zus',
      'zus coffee',
      'tim hortons',
      'bo coffee',
      'dunkin',
      'krispy kreme',
      'jco',
      'grabfood',
      'foodpanda',
      'milk tea',
      'milktea',
      'coco',
      'macao',
      'gong cha',
      'coffee',
      'cafe',
      'lunch',
      'dinner',
      'breakfast',
      'merienda',
      'brunch',
      'ramen',
      'samgyup',
      'samgyupsal',
      'buffet',
      'vikings',
      'restaurant',
      'bakery',
      'goldilocks',
      'red ribbon',
      'carinderia',
      'silog',
      'sisig',
      'milktea',
    ],
  },
  bills: {
    aliases: ['bills', 'bill', 'utilities', 'utility', 'internet', 'telecom'],
    keywords: [
      'meralco',
      'maynilad',
      'manila water',
      'primewater',
      'pldt',
      'globe',
      'smart',
      'converge',
      'dito',
      'skycable',
      'cignal',
      'internet',
      'wifi',
      'fiber',
      'electric',
      'electricity',
      'kuryente',
      'water',
      'tubig',
      'postpaid',
      'prepaid',
      'load',
      'bill',
      'bills',
      'utilities',
      'utility',
    ],
  },
  transportation: {
    aliases: ['transportation', 'transport', 'transpo', 'commute', 'fuel', 'gas', 'auto', 'car'],
    keywords: [
      'grab',
      'grabcar',
      'angkas',
      'joyride',
      'moveit',
      'lalamove',
      'indrive',
      'petron',
      'shell',
      'caltex',
      'unioil',
      'seaoil',
      'cleanfuel',
      'phoenix',
      'gas',
      'gasoline',
      'fuel',
      'diesel',
      'toll',
      'autosweep',
      'easytrip',
      'rfid',
      'slex',
      'nlex',
      'skyway',
      'calax',
      'parking',
      'mrt',
      'lrt',
      'beep',
      'jeep',
      'jeepney',
      'bus',
      'uv',
      'taxi',
      'tricycle',
      'fare',
      'pamasahe',
      'commute',
      'ev charging',
      'charging',
    ],
  },
  healthcare: {
    aliases: ['healthcare', 'health', 'medical', 'medicine', 'pharmacy', 'wellness'],
    keywords: [
      'mercury',
      'mercury drug',
      'watsons',
      'southstar',
      'tgp',
      'generics',
      'hospital',
      'st lukes',
      'makati med',
      'medical city',
      'clinic',
      'doctor',
      'dentist',
      'dental',
      'medicine',
      'meds',
      'gamot',
      'vitamins',
      'pharmacy',
      'checkup',
      'lab',
      'xray',
      'blood test',
      'hmo',
      'maxicare',
      'intellicare',
      'optical',
      'eyeglasses',
    ],
  },
  subscription: {
    aliases: ['subscription', 'subscriptions', 'streaming', 'saas'],
    keywords: [
      'netflix',
      'spotify',
      'youtube',
      'youtube premium',
      'icloud',
      'google one',
      'chatgpt',
      'openai',
      'claude',
      'anthropic',
      'gemini',
      'disney',
      'disney plus',
      'prime',
      'amazon prime',
      'hbo',
      'max',
      'canva',
      'microsoft',
      'office 365',
      'adobe',
      'apple music',
      'apple one',
      'dropbox',
      'notion',
      'subscription',
    ],
  },
  games: {
    aliases: ['games', 'game', 'gaming', 'entertainment'],
    keywords: [
      'steam',
      'playstation',
      'psn',
      'ps plus',
      'xbox',
      'game pass',
      'nintendo',
      'eshop',
      'valorant',
      'mlbb',
      'mobile legends',
      'genshin',
      'honkai',
      'roblox',
      'codashop',
      'unipin',
      'razer',
      'razer gold',
      'datablitz',
      'game',
      'games',
      'gaming',
      'cinema',
      'movie',
      'imax',
      'arcade',
      'timezone',
    ],
  },
  clothing: {
    aliases: ['clothing', 'clothes', 'apparel', 'fashion'],
    keywords: [
      'uniqlo',
      'nike',
      'adidas',
      'zara',
      'bench',
      'penshoppe',
      'oxygen',
      'regatta',
      'decathlon',
      'shoes',
      'sneakers',
      'shirt',
      'tshirt',
      'pants',
      'jeans',
      'dress',
      'jacket',
      'socks',
      'underwear',
      'clothes',
      'clothing',
      'apparel',
    ],
  },
  technology: {
    aliases: ['technology', 'tech', 'gadgets', 'electronics'],
    keywords: [
      'power mac',
      'beyond the box',
      'digital walker',
      'silicon valley',
      'octagon',
      'pc express',
      'easypc',
      'anker',
      'ugreen',
      'baseus',
      'logitech',
      'samsung',
      'xiaomi',
      'charger',
      'cable',
      'powerbank',
      'laptop',
      'phone',
      'iphone',
      'mouse',
      'keyboard',
      'earphones',
      'airpods',
      'headset',
      'monitor',
      'ssd',
      'gadget',
      'tech',
    ],
  },
  rent: {
    aliases: ['rent', 'housing', 'condo', 'home'],
    keywords: [
      'rent',
      'rental',
      'condo',
      'assoc dues',
      'association dues',
      'condo dues',
      'dorm',
      'apartment',
      'boarding',
      'landlord',
      'lease',
    ],
  },
  loan: {
    aliases: ['loan', 'loans', 'debt', 'amortization', 'credit'],
    keywords: [
      'loan',
      'amortization',
      'installment',
      'car loan',
      'home loan',
      'housing loan',
      'pagibig',
      'pag-ibig',
      'sss loan',
      'spaylater',
      'sloan',
      'gloan',
      'ggives',
      'billease',
      'home credit',
      'atome',
      'maya credit',
      'monthly due',
    ],
  },
  service: {
    aliases: ['service', 'services', 'personal care', 'maintenance'],
    keywords: [
      'haircut',
      'barber',
      'barbershop',
      'salon',
      'massage',
      'spa',
      'laundry',
      'dry clean',
      'repair',
      'carwash',
      'car wash',
      'vulcanizing',
      'pms',
      'oil change',
      'cleaning',
      'aircon cleaning',
      'plumber',
      'electrician',
      'delivery',
      'courier',
      'lbc',
      'jnt',
      'flash express',
      'service',
    ],
  },
  'household items': {
    aliases: ['household items', 'household', 'home supplies', 'supplies', 'shopping'],
    keywords: [
      'ikea',
      'ace hardware',
      'handyman',
      'wilcon',
      'true value',
      'mr diy',
      'daiso',
      'miniso',
      'japan home',
      'shopee',
      'lazada',
      'tiktok shop',
      'detergent',
      'fabcon',
      'soap',
      'shampoo',
      'toothpaste',
      'tissue',
      'dishwashing',
      'sponge',
      'trash bag',
      'kitchen',
      'appliance',
      'furniture',
      'household',
      'toiletries',
    ],
  },
};

function getUsageCounts(usageMap, categoryId) {
  if (!usageMap || !categoryId) return { recentCount: 0, totalCount: 0 };
  const entry =
    usageMap instanceof Map ? usageMap.get(categoryId) : usageMap[categoryId];
  if (!entry || typeof entry !== 'object') return { recentCount: 0, totalCount: 0 };
  const recentCount = Number(entry.recent_count ?? entry.recentCount ?? 0) || 0;
  const totalCount = Number(entry.total_count ?? entry.totalCount ?? 0) || 0;
  return { recentCount, totalCount };
}

function getStarterKeywordsForCategory(categoryName) {
  const normName = normalizePhrase(categoryName);
  if (!normName) return [];
  const collected = [];
  for (const [groupKey, group] of Object.entries(PH_STARTER_KEYWORDS)) {
    if (
      normName === groupKey ||
      group.aliases.some((alias) => normName === alias || normName.includes(alias))
    ) {
      collected.push(...group.keywords);
    }
  }
  return collected;
}

function computeMemoryScore(statsForCategory, normDesc, descTokens) {
  if (!statsForCategory || statsForCategory.length === 0) return 0;
  let score = 0;

  for (const row of statsForCategory) {
    const kw = normalizePhrase(row.keyword);
    if (!kw) continue;
    const kwType = String(row.keyword_type || '').toLowerCase();
    const hit = Math.max(1, Number(row.hit_count ?? row.hitCount ?? 1) || 1);

    if (kwType === 'phrase') {
      if (kw === normDesc) {
        score += 100 + Math.min(hit, 50) * 2;
      } else if (
        kw.length >= 2 &&
        (kw.startsWith(normDesc) || normDesc.startsWith(kw))
      ) {
        score += 65 + Math.min(hit, 30);
      }
    } else if (kwType === 'token' && descTokens.length > 0) {
      let bestTokenScore = 0;
      for (const tok of descTokens) {
        if (kw === tok) {
          bestTokenScore = Math.max(bestTokenScore, 35 + Math.min(hit, 20));
        } else if (
          tok.length >= 3 &&
          (kw.startsWith(tok) || (kw.length >= 3 && tok.startsWith(kw)))
        ) {
          bestTokenScore = Math.max(bestTokenScore, 21 + Math.min(hit, 20));
        }
      }
      score += bestTokenScore;
    }
  }

  return score;
}

function computeFallbackScore(categoryName, normDesc, descTokens) {
  const starterKeywords = getStarterKeywordsForCategory(categoryName);
  if (starterKeywords.length === 0) return 0;

  let score = 0;
  const matchedUnits = new Set();

  // Check multi-word starter phrases against full normalized description
  for (const kw of starterKeywords) {
    if (!kw.includes(' ')) continue;
    if (normDesc === kw || normDesc.includes(kw)) {
      matchedUnits.add(kw);
      score += 25;
      break;
    }
    if (normDesc.length >= 3 && kw.startsWith(normDesc)) {
      matchedUnits.add(kw);
      score += 20;
      break;
    }
  }

  // Check single-word / token matches (+25 exact, +20 prefix)
  const queryTerms =
    descTokens.length > 0
      ? descTokens
      : normDesc.length >= 2 && !normDesc.includes(' ')
        ? [normDesc]
        : [];

  for (const term of queryTerms) {
    if (matchedUnits.has(term)) continue;
    let bestTermScore = 0;
    for (const kw of starterKeywords) {
      if (kw.includes(' ')) continue;
      if (kw === term) {
        bestTermScore = 25;
        break;
      }
      if (term.length >= 3 && kw.startsWith(term)) {
        bestTermScore = Math.max(bestTermScore, 20);
      }
    }
    if (bestTermScore > 0) {
      matchedUnits.add(term);
      score += bestTermScore;
    }
  }

  return score;
}

/**
 * Ranks categories based on usage frequency (when autoSortEnabled) and live description typing
 * (personal keyword memory + PH starter fallback).
 *
 * @returns {{
 *   orderedCategories: Array,
 *   suggestedCategoryId: string | null,
 *   confidence: number,
 *   reason: 'memory' | 'fallback' | null,
 * }}
 */
export function rankCategories({
  categories = [],
  description = '',
  usageMap = null,
  keywordStats = [],
  autoSortEnabled = true,
} = {}) {
  const list = Array.isArray(categories) ? categories : [];
  if (list.length === 0) {
    return {
      orderedCategories: [],
      suggestedCategoryId: null,
      confidence: 0,
      reason: null,
    };
  }

  const normDesc = normalizePhrase(description);
  const autoSort = Boolean(autoSortEnabled);

  const sortOrderOf = (cat, fallbackIdx) => {
    const n = Number(cat?.sort_order ?? cat?.sortOrder);
    return Number.isFinite(n) ? n : fallbackIdx;
  };

  if (normDesc.length < 2) {
    if (!autoSort) {
      return {
        orderedCategories: [...list],
        suggestedCategoryId: null,
        confidence: 0,
        reason: null,
      };
    }

    const decorated = list.map((category, idx) => {
      const { recentCount, totalCount } = getUsageCounts(usageMap, category?.id);
      const baseUsageScore = recentCount * 2 + totalCount;
      return {
        category,
        idx,
        sortOrder: sortOrderOf(category, idx),
        baseUsageScore,
      };
    });

    decorated.sort((a, b) => {
      if (b.baseUsageScore !== a.baseUsageScore) return b.baseUsageScore - a.baseUsageScore;
      if (a.sortOrder !== b.sortOrder) return a.sortOrder - b.sortOrder;
      return a.idx - b.idx;
    });

    return {
      orderedCategories: decorated.map((d) => d.category),
      suggestedCategoryId: null,
      confidence: 0,
      reason: null,
    };
  }

  // Group keyword stats by category_id for O(1) lookup per category
  const statsByCategory = new Map();
  for (const stat of keywordStats || []) {
    if (!stat || !stat.category_id) continue;
    const arr = statsByCategory.get(stat.category_id);
    if (arr) {
      arr.push(stat);
    } else {
      statsByCategory.set(stat.category_id, [stat]);
    }
  }

  const descTokens = extractTokens(normDesc);

  const scored = list.map((category, idx) => {
    const { recentCount, totalCount } = getUsageCounts(usageMap, category?.id);
    const baseUsageScore = recentCount * 2 + totalCount;
    const memoryScore = computeMemoryScore(
      statsByCategory.get(category?.id),
      normDesc,
      descTokens,
    );
    const fallbackScore = computeFallbackScore(category?.name, normDesc, descTokens);
    const typingScore = memoryScore + fallbackScore;
    const totalScore = typingScore * 1000 + (autoSort ? baseUsageScore : 0);

    return {
      category,
      idx,
      sortOrder: sortOrderOf(category, idx),
      baseUsageScore,
      memoryScore,
      fallbackScore,
      typingScore,
      totalScore,
    };
  });

  scored.sort((a, b) => {
    if (b.totalScore !== a.totalScore) return b.totalScore - a.totalScore;
    if (a.sortOrder !== b.sortOrder) return a.sortOrder - b.sortOrder;
    return a.idx - b.idx;
  });

  const top = scored[0];
  const hasSuggestion = Boolean(top && top.typingScore >= 20 && top.category?.id);
  const reason = hasSuggestion ? (top.memoryScore > 0 ? 'memory' : 'fallback') : null;
  const confidence = hasSuggestion
    ? Math.min(1, Number((top.typingScore / 100).toFixed(2)))
    : 0;

  return {
    orderedCategories: scored.map((s) => s.category),
    suggestedCategoryId: hasSuggestion ? top.category.id : null,
    confidence,
    reason,
  };
}

// Lightweight in-memory dedup + pub/sub so useExpenses and useCategories never double-count RPCs
const recentKeywordRecordTimestamps = new Map();
const keywordRecordedListeners = new Set();

export function claimKeywordUsageRecord(userId, description, categoryId, dedupWindowMs = 1500) {
  const phrase = normalizePhrase(description);
  if (!userId || !categoryId || phrase.length < 2) return false;
  const key = `${userId}|${categoryId}|${phrase}`;
  const now = Date.now();
  const prev = recentKeywordRecordTimestamps.get(key);
  if (prev !== undefined && now - prev < dedupWindowMs) {
    return false;
  }
  recentKeywordRecordTimestamps.set(key, now);
  if (recentKeywordRecordTimestamps.size > 200) {
    for (const [k, ts] of recentKeywordRecordTimestamps.entries()) {
      if (now - ts >= dedupWindowMs) recentKeywordRecordTimestamps.delete(k);
    }
  }
  return true;
}

export function notifyKeywordUsageRecorded(userId, description, categoryId, sourceId = null) {
  for (const listener of keywordRecordedListeners) {
    try {
      listener({ userId, description, categoryId, sourceId });
    } catch {
      // Ignore listener errors
    }
  }
}

export function subscribeKeywordUsageRecorded(listener) {
  keywordRecordedListeners.add(listener);
  return () => {
    keywordRecordedListeners.delete(listener);
  };
}
