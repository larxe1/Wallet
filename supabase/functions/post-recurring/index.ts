import { createClient } from 'https://esm.sh/@supabase/supabase-js@2'

function getManilaTodayYmd(): { year: number; month: number; day: number; ymd: string } {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Manila',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date())

  const year = Number(parts.find((p) => p.type === 'year')?.value)
  const month = Number(parts.find((p) => p.type === 'month')?.value)
  const day = Number(parts.find((p) => p.type === 'day')?.value)
  const ymd = `${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`
  return { year, month, day, ymd }
}

function daysInMonth(year: number, month: number): number {
  return new Date(Date.UTC(year, month, 0)).getUTCDate()
}

function formatYmd(year: number, month: number, day: number): string {
  return `${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`
}

function parseYmd(dateStr: string | null | undefined): { year: number; month: number; day: number } | null {
  if (!dateStr) return null
  const m = String(dateStr).trim().match(/^(\d{4})-(\d{2})-(\d{2})/)
  if (!m) return null
  return { year: Number(m[1]), month: Number(m[2]), day: Number(m[3]) }
}

function addDaysYmd(ymd: string, days: number): string {
  const p = parseYmd(ymd)
  if (!p) return ymd
  const dt = new Date(Date.UTC(p.year, p.month - 1, p.day + days))
  return formatYmd(dt.getUTCFullYear(), dt.getUTCMonth() + 1, dt.getUTCDate())
}

function isUniqueViolationError(err: { code?: string; message?: string } | null | undefined): boolean {
  if (!err) return false
  return String(err.code || '') === '23505'
}

function isColumnMissingError(err: { code?: string; message?: string } | null | undefined): boolean {
  if (!err) return false
  const code = String(err.code || '').toUpperCase()
  const msg = String(err.message || '').toLowerCase()
  return code === '42703' || code === 'PGRST204' || msg.includes('recurring_occurrence_date')
}

function computeDueDatesForRule(
  rule: Record<string, unknown>,
  today: { year: number; month: number; day: number; ymd: string },
): string[] {
  const freq = String(rule.frequency_type || 'monthly').toLowerCase()
  if (freq === 'flexible_monthly' || rule.is_variable_bill === true) {
    return []
  }

  const maxDay = daysInMonth(today.year, today.month)
  const endOfMonth = rule.end_of_month === true
  const end = parseYmd(rule.end_date as string | null)
  const endStr = end ? formatYmd(end.year, end.month, end.day) : null

  if (freq === 'monthly') {
    const dom = Math.max(1, Number(rule.day_of_month || 1))
    const clampedDay = endOfMonth ? maxDay : Math.min(dom, maxDay)
    const dueYmd = formatYmd(today.year, today.month, clampedDay)
    const start = parseYmd(rule.start_date as string | null)
    if (start) {
      const startStr = formatYmd(start.year, start.month, start.day)
      if (dueYmd < startStr) {
        return []
      }
    }
    if (endStr && dueYmd > endStr) {
      return []
    }
    if (dueYmd <= today.ymd) {
      return [dueYmd]
    }
    return []
  }

  if (freq === 'semi_annual' || freq === 'annual') {
    const stepMonths = freq === 'semi_annual' ? 6 : 12
    const anchor = parseYmd(rule.start_date as string | null)
    if (!anchor) return []
    const monthsDiff = (today.year - anchor.year) * 12 + (today.month - anchor.month)
    if (monthsDiff < 0 || monthsDiff % stepMonths !== 0) return []
    const desiredDay = Math.max(1, Number(rule.day_of_month || anchor.day))
    const clampedDay = endOfMonth ? maxDay : Math.min(desiredDay, maxDay)
    const dueYmd = formatYmd(today.year, today.month, clampedDay)
    if (endStr && dueYmd > endStr) {
      return []
    }
    if (dueYmd <= today.ymd) {
      return [dueYmd]
    }
    return []
  }

  if (freq === 'interval') {
    const start = parseYmd(rule.start_date as string | null)
    const intervalDays = Number(rule.interval_days || 0)
    if (!start || intervalDays <= 0) return []

    const lastPosted = parseYmd(rule.last_posted_date as string | null)
    let cursor = lastPosted
      ? addDaysYmd(formatYmd(lastPosted.year, lastPosted.month, lastPosted.day), intervalDays)
      : formatYmd(start.year, start.month, start.day)

    const dueDates: string[] = []
    let safety = 0
    const maxDueYmd = endStr && endStr < today.ymd ? endStr : today.ymd
    while (cursor <= maxDueYmd && safety < 500) {
      dueDates.push(cursor)
      cursor = addDaysYmd(cursor, intervalDays)
      safety++
    }
    return dueDates
  }

  return []
}

Deno.serve(async (_req) => {
  try {
    const supabaseUrl = Deno.env.get('SUPABASE_URL')
    const supabaseServiceRoleKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')

    if (!supabaseUrl || !supabaseServiceRoleKey) {
      throw new Error('Missing Supabase environment variables')
    }

    const supabase = createClient(supabaseUrl, supabaseServiceRoleKey)
    const today = getManilaTodayYmd()
    const monthStart = formatYmd(today.year, today.month, 1)
    const monthEnd = formatYmd(today.year, today.month, daysInMonth(today.year, today.month))

    const { data: recurringRules, error: fetchError } = await supabase
      .from('recurring_transactions')
      .select('*')
      .eq('is_active', true)

    if (fetchError) {
      throw fetchError
    }

    let postedCount = 0
    let skippedCount = 0
    let errorCount = 0

    for (const rule of recurringRules || []) {
      const freq = String(rule.frequency_type || 'monthly').toLowerCase()
      if (freq === 'flexible_monthly' || rule.is_variable_bill === true) {
        skippedCount++
        continue
      }

      const dueDates = computeDueDatesForRule(rule, today)
      if (dueDates.length === 0) {
        skippedCount++
        continue
      }

      const isIncome = String(rule.type || 'expense').toLowerCase() === 'income'
      let lastPostedToRecord: string | null = null

      if (freq === 'monthly' || freq === 'semi_annual' || freq === 'annual') {
        const dueDate = dueDates[0]
        const lastPosted = parseYmd(rule.last_posted_date)
        const lastPostedStr = lastPosted
          ? formatYmd(lastPosted.year, lastPosted.month, lastPosted.day)
          : null

        if (lastPostedStr !== null && lastPostedStr >= dueDate) {
          skippedCount++
          continue
        }

        // Strict deduplication by recurring_occurrence_date OR legacy recurring_id in target month
        const table = isIncome ? 'income' : 'expenses'
        const dateCol = isIncome ? 'income_date' : 'expense_date'
        let { data: existingRows, error: dedupErr } = await supabase
          .from(table)
          .select('id')
          .eq('user_id', rule.user_id)
          .eq('recurring_id', rule.id)
          .or(
            `recurring_occurrence_date.eq.${dueDate},and(recurring_occurrence_date.is.null,${dateCol}.gte.${monthStart},${dateCol}.lte.${monthEnd})`,
          )
          .limit(1)

        if (dedupErr && isColumnMissingError(dedupErr)) {
          const legacyRes = await supabase
            .from(table)
            .select('id')
            .eq('user_id', rule.user_id)
            .eq('recurring_id', rule.id)
            .gte(dateCol, monthStart)
            .lte(dateCol, monthEnd)
            .limit(1)
          existingRows = legacyRes.data
          dedupErr = legacyRes.error
        }

        if (dedupErr) {
          console.error(`Error checking duplicates for recurring_id ${rule.id}:`, dedupErr)
          errorCount++
          continue
        }

        if (existingRows && existingRows.length > 0) {
          lastPostedToRecord = dueDate
          skippedCount++
        } else {
          const insertError = await insertRecurringRow(supabase, rule, dueDate, isIncome)
          if (insertError) {
            if (isUniqueViolationError(insertError)) {
              skippedCount++
              lastPostedToRecord = dueDate
            } else {
              console.error(`Error inserting ${table} for recurring_id ${rule.id}:`, insertError)
              errorCount++
              continue
            }
          } else {
            lastPostedToRecord = dueDate
            postedCount++
          }
        }
      } else if (freq === 'interval') {
        const table = isIncome ? 'income' : 'expenses'
        const dateCol = isIncome ? 'income_date' : 'expense_date'
        const minDue = dueDates[0]
        const maxDue = dueDates[dueDates.length - 1]

        let { data: existingRows, error: dedupErr } = await supabase
          .from(table)
          .select(`${dateCol}, recurring_occurrence_date`)
          .eq('user_id', rule.user_id)
          .eq('recurring_id', rule.id)
          .or(
            `and(recurring_occurrence_date.gte.${minDue},recurring_occurrence_date.lte.${maxDue}),and(recurring_occurrence_date.is.null,${dateCol}.gte.${minDue},${dateCol}.lte.${maxDue})`,
          )

        if (dedupErr && isColumnMissingError(dedupErr)) {
          const legacyRes = await supabase
            .from(table)
            .select(dateCol)
            .eq('user_id', rule.user_id)
            .eq('recurring_id', rule.id)
            .gte(dateCol, minDue)
            .lte(dateCol, maxDue)
          existingRows = legacyRes.data
          dedupErr = legacyRes.error
        }

        if (dedupErr) {
          console.error(`Error checking interval duplicates for recurring_id ${rule.id}:`, dedupErr)
          errorCount++
          continue
        }

        const existingDateSet = new Set(
          (existingRows || []).map((r: Record<string, unknown>) =>
            String(r.recurring_occurrence_date || r[dateCol] || '').slice(0, 10),
          ),
        )

        for (const dueDate of dueDates) {
          if (existingDateSet.has(dueDate)) {
            skippedCount++
            lastPostedToRecord = dueDate
            continue
          }

          const insertError = await insertRecurringRow(supabase, rule, dueDate, isIncome)
          if (insertError) {
            if (isUniqueViolationError(insertError)) {
              existingDateSet.add(dueDate)
              lastPostedToRecord = dueDate
              skippedCount++
              continue
            }
            console.error(`Error inserting interval ${table} for recurring_id ${rule.id}:`, insertError)
            errorCount++
            continue
          }
          existingDateSet.add(dueDate)
          lastPostedToRecord = dueDate
          postedCount++
        }
      }

      if (lastPostedToRecord) {
        const existingLastPosted = rule.last_posted_date
          ? String(rule.last_posted_date).slice(0, 10)
          : null
        if (!existingLastPosted || lastPostedToRecord > existingLastPosted) {
          const { error: updateError } = await supabase
            .from('recurring_transactions')
            .update({ last_posted_date: lastPostedToRecord })
            .eq('id', rule.id)

          if (updateError) {
            console.error(`Error updating last_posted_date for recurring_id ${rule.id}:`, updateError)
            errorCount++
          }
        }
      }
    }

    const summary = {
      message: 'Recurring transactions processing completed',
      timezone: 'Asia/Manila',
      date: today.ymd,
      stats: {
        total_active_rules: (recurringRules || []).length,
        posted: postedCount,
        skipped: skippedCount,
        errors: errorCount,
      },
    }

    return new Response(JSON.stringify(summary), {
      headers: { 'Content-Type': 'application/json' },
    })
  } catch (error) {
    console.error('Edge Function Error:', error)
    return new Response(JSON.stringify({ error: (error as Error).message }), {
      status: 500,
      headers: { 'Content-Type': 'application/json' },
    })
  }
})

async function insertRecurringRow(
  supabase: ReturnType<typeof createClient>,
  rule: Record<string, unknown>,
  postDateStr: string,
  isIncome: boolean,
) {
  if (isIncome) {
    const payload = {
      user_id: rule.user_id,
      wallet_id: rule.wallet_id,
      amount: rule.amount,
      description: rule.description || 'Recurring Income',
      income_date: postDateStr,
      recurring_id: rule.id,
      recurring_occurrence_date: postDateStr,
      budget_allocation: 'budget',
    }
    const { error } = await supabase.from('income').insert(payload)
    if (error && isColumnMissingError(error)) {
      const { recurring_occurrence_date: _omitOcc, ...legacyPayload } = payload
      const retry = await supabase.from('income').insert(legacyPayload)
      return retry.error
    }
    return error
  }

  const payload = {
    user_id: rule.user_id,
    wallet_id: rule.wallet_id,
    category_id: rule.category_id,
    payment_method_id: rule.payment_method_id,
    amount: rule.amount,
    description: rule.description || 'Recurring Expense',
    expense_date: postDateStr,
    is_recurring: true,
    recurring_id: rule.id,
    recurring_occurrence_date: postDateStr,
    expense_class: rule.expense_class || 'essential',
  }
  const { error } = await supabase.from('expenses').insert(payload)
  if (error && isColumnMissingError(error)) {
    const { recurring_occurrence_date: _omitOcc, ...legacyPayload } = payload
    const retry = await supabase.from('expenses').insert(legacyPayload)
    return retry.error
  }
  return error
}
