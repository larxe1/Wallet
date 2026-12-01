import React from 'react';
import {
  BookOpen,
  Briefcase,
  Brush,
  Bus,
  Car,
  CreditCard,
  Dumbbell,
  Film,
  Gamepad2,
  Gift,
  Heart,
  HeartPulse,
  Home,
  Laptop,
  Package,
  PawPrint,
  Plane,
  Receipt,
  Repeat,
  Shirt,
  ShoppingCart,
  Tag,
  Utensils,
  Wallet,
  Wrench,
  Zap,
} from 'lucide-react';

export const CATEGORY_ICON_OPTIONS = [
  { key: 'home', label: 'Home', Icon: Home },
  { key: 'grocery', label: 'Grocery', Icon: ShoppingCart },
  { key: 'restaurant', label: 'Dining', Icon: Utensils },
  { key: 'bills', label: 'Bills', Icon: Receipt },
  { key: 'subscription', label: 'Recurring', Icon: Repeat },
  { key: 'transit', label: 'Transit', Icon: Bus },
  { key: 'car', label: 'Auto', Icon: Car },
  { key: 'work', label: 'Work', Icon: Briefcase },
  { key: 'household', label: 'Household', Icon: Brush },
  { key: 'tech', label: 'Tech', Icon: Laptop },
  { key: 'health', label: 'Health', Icon: HeartPulse },
  { key: 'service', label: 'Service', Icon: Wrench },
  { key: 'clothing', label: 'Clothing', Icon: Shirt },
  { key: 'utilities', label: 'Utilities', Icon: Zap },
  { key: 'games', label: 'Games', Icon: Gamepad2 },
  { key: 'entertainment', label: 'Media', Icon: Film },
  { key: 'fitness', label: 'Fitness', Icon: Dumbbell },
  { key: 'savings', label: 'Savings', Icon: Wallet },
  { key: 'card', label: 'Card', Icon: CreditCard },
  { key: 'gift', label: 'Gift', Icon: Gift },
  { key: 'travel', label: 'Travel', Icon: Plane },
  { key: 'education', label: 'Study', Icon: BookOpen },
  { key: 'pets', label: 'Pets', Icon: PawPrint },
  { key: 'tag', label: 'General', Icon: Tag },
];

const EXTRA_ICONS = {
  package: Package,
  favorite: Heart,
};

const ICON_BY_KEY = CATEGORY_ICON_OPTIONS.reduce((acc, opt) => {
  acc[opt.key] = opt.Icon;
  return acc;
}, { ...EXTRA_ICONS });

// Maps legacy Unicode emoji codepoints saved in existing Supabase rows to vector icon keys.
const LEGACY_CODEPOINT_TO_KEY = new Map([
  [0x1F3E0, 'home'],
  [0x1F354, 'restaurant'],
  [0x1F6D2, 'grocery'],
  [0x1F504, 'subscription'],
  [0x1F68C, 'transit'],
  [0x1F4BC, 'work'],
  [0x1F9FE, 'bills'],
  [0x1F9FB, 'household'],
  [0x1F4BB, 'tech'],
  [0x1F3E5, 'health'],
  [0x1F6E0, 'service'],
  [0x1F455, 'clothing'],
  [0x1F697, 'car'],
  [0x26A1, 'utilities'],
  [0x1F3AE, 'games'],
  [0x1F3AC, 'entertainment'],
  [0x1F3CB, 'fitness'],
  [0x1F4B0, 'savings'],
  [0x1F4B3, 'card'],
  [0x1F4E6, 'package'],
  [0x2764, 'favorite'],
  [0x1F381, 'gift'],
  [0x2708, 'travel'],
  [0x1F4DA, 'education'],
  [0x1F454, 'work'],
  [0x1F43E, 'pets'],
  [0x1F3F7, 'tag'],
]);

export function normalizeCategoryIconKey(storedIcon, categoryName) {
  const rawKey = String(storedIcon || '').trim().toLowerCase();
  if (rawKey && ICON_BY_KEY[rawKey]) {
    return rawKey;
  }

  const trimmed = String(storedIcon || '').trim();
  if (trimmed) {
    const cp = trimmed.codePointAt(0);
    if (cp && LEGACY_CODEPOINT_TO_KEY.has(cp)) {
      return LEGACY_CODEPOINT_TO_KEY.get(cp);
    }
  }

  const name = String(categoryName || '').trim().toLowerCase();
  if (name.includes('rent') || name.includes('home')) return 'home';
  if (name.includes('grocer')) return 'grocery';
  if (name.includes('food') || name.includes('restaur') || name.includes('din')) return 'restaurant';
  if (name.includes('bill') || name.includes('util') || name.includes('electr')) return 'bills';
  if (name.includes('subscri')) return 'subscription';
  if (name.includes('transp') || name.includes('transit') || name.includes('commute')) return 'transit';
  if (name.includes('car') || name.includes('auto') || name.includes('loan')) return 'car';
  if (name.includes('work') || name.includes('school')) return 'work';
  if (name.includes('house')) return 'household';
  if (name.includes('tech')) return 'tech';
  if (name.includes('health') || name.includes('med')) return 'health';
  if (name.includes('service')) return 'service';
  if (name.includes('cloth')) return 'clothing';
  if (name.includes('game')) return 'games';
  if (name.includes('pet')) return 'pets';
  return 'tag';
}

export default function CategoryIcon({
  categoryName,
  storedIcon,
  size = 15,
  strokeWidth = 1.9,
  className = '',
  style,
}) {
  const key = normalizeCategoryIconKey(storedIcon, categoryName);
  const Icon = ICON_BY_KEY[key] || Tag;
  return (
    <Icon
      size={size}
      strokeWidth={strokeWidth}
      className={className}
      style={style}
      aria-hidden="true"
    />
  );
}
