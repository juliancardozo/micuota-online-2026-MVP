package com.micuota.mvp.service;

import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Mide visita, cuenta, primer cobro enviado, primer cobro pagado y vuelta al mes siguiente. */
@Service
public class FunnelService {

    private static final ZoneId ZONE = ZoneId.of("America/Montevideo");
    private static final int MONTHS = 6;
    private static final int MAX_SOURCES_PER_DAY = 40;
    private static final int MAX_VISITS_PER_IP_AND_HOUR = 30;

    // Pagado implica enviado: si no, un pago registrado a mano sin compartir el link dejaria el embudo incoherente.
    private static final String ACCOUNTS_SQL = """
        with ops as (
            select u.tenant_id,
                   po.shared_at is not null or exists (
                       select 1 from payment_events e where e.operation_id = po.id and e.event_type = 'PAYMENT_LINK_SENT') as sent,
                   case when po.status = 'SUCCESS'
                        then cast(date_trunc('month', po.paid_at at time zone 'America/Montevideo') as date) end as paid_month
            from payment_operations po
            join teacher_profiles tp on tp.id = po.teacher_id
            join users u on u.id = tp.user_id
        ), firsts as (
            select tenant_id, bool_or(sent) as sent, min(paid_month) as first_paid from ops group by tenant_id
        )
        select cast(date_trunc('month', t.created_at at time zone 'America/Montevideo') as date) as created_month,
               t.signup_source, coalesce(f.sent, false) as sent, f.first_paid,
               exists (select 1 from ops o where o.tenant_id = t.id
                       and o.paid_month = cast(f.first_paid + interval '1 month' as date)) as second_month
        from tenants t left join firsts f on f.tenant_id = t.id
        where t.signup_source is not null
        """;

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final Map<String, Integer> visitsByIp = new HashMap<>();
    private long currentHour;

    @org.springframework.beans.factory.annotation.Autowired
    public FunnelService(JdbcTemplate jdbc) {
        this(jdbc, Clock.system(ZONE));
    }

    FunnelService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** La IP solo se usa en memoria, hasta una hora, para frenar abusos. No se guarda. */
    @Transactional
    public void recordVisit(String rawSource, String ip) {
        String source = SiteSource.clean(rawSource);
        if (SiteSource.isTest(source) || !allow(ip)) {
            return;
        }
        Date today = Date.valueOf(LocalDate.now(clock.withZone(ZONE)));
        Integer others = jdbc.queryForObject(
            "select count(*) from site_visits_daily where visit_day = ? and source <> ?", Integer.class, today, source);
        jdbc.update("""
            insert into site_visits_daily (visit_day, source, visits) values (?, ?, 1)
            on conflict (visit_day, source) do update set visits = site_visits_daily.visits + 1
            """, today, others != null && others >= MAX_SOURCES_PER_DAY ? SiteSource.OTHER : source);
    }

    private synchronized boolean allow(String ip) {
        long hour = clock.instant().getEpochSecond() / 3600;
        if (hour != currentHour) {
            visitsByIp.clear();
            currentHour = hour;
        }
        return visitsByIp.merge(String.valueOf(ip), 1, Integer::sum) <= MAX_VISITS_PER_IP_AND_HOUR;
    }

    private record Visits(YearMonth month, String source, long count) {
    }

    private record Account(YearMonth month, String source, boolean sent, YearMonth firstPaid, boolean secondMonth) {
    }

    @Transactional(readOnly = true)
    public FunnelView funnel() {
        YearMonth current = YearMonth.now(clock.withZone(ZONE));
        YearMonth from = current.minusMonths(MONTHS - 1L);
        List<Visits> visits = jdbc.query(
            "select visit_day, source, visits from site_visits_daily where visit_day >= ?",
            (row, n) -> new Visits(YearMonth.from(row.getDate(1).toLocalDate()), row.getString(2), row.getLong(3)),
            Date.valueOf(from.atDay(1)));
        List<Account> accounts = jdbc.query(ACCOUNTS_SQL, (row, n) -> {
            Date firstPaid = row.getDate("first_paid");
            return new Account(
                YearMonth.from(row.getDate("created_month").toLocalDate()),
                row.getString("signup_source"),
                row.getBoolean("sent"),
                firstPaid == null ? null : YearMonth.from(firstPaid.toLocalDate()),
                row.getBoolean("second_month"));
        }).stream().filter(a -> !a.month().isBefore(from) && !SiteSource.isTest(a.source())).toList();

        Date since = jdbc.queryForObject("select min(visit_day) from site_visits_daily", Date.class);
        List<FunnelView.Row> byMonth = group(visits, accounts, v -> v.month().toString(), a -> a.month().toString(), current);
        List<FunnelView.Row> bySource = new ArrayList<>(group(visits, accounts, Visits::source, Account::source, current));
        bySource.sort(Comparator.comparingLong(FunnelView.Row::accounts).thenComparingLong(FunnelView.Row::visits).reversed());
        return new FunnelView(since == null ? null : since.toLocalDate(), row("total", visits, accounts, current), byMonth, bySource);
    }

    private static List<FunnelView.Row> group(
        List<Visits> visits, List<Account> accounts, Function<Visits, String> visitKey, Function<Account, String> accountKey, YearMonth current
    ) {
        Map<String, List<Visits>> visitGroups = new TreeMap<>();
        Map<String, List<Account>> accountGroups = new TreeMap<>();
        visits.forEach(v -> visitGroups.computeIfAbsent(visitKey.apply(v), k -> new ArrayList<>()).add(v));
        accounts.forEach(a -> accountGroups.computeIfAbsent(accountKey.apply(a), k -> new ArrayList<>()).add(a));
        visitGroups.keySet().forEach(key -> accountGroups.putIfAbsent(key, List.of()));
        return accountGroups.entrySet().stream()
            .map(e -> row(e.getKey(), visitGroups.getOrDefault(e.getKey(), List.of()), e.getValue(), current)).toList();
    }

    private static FunnelView.Row row(String label, List<Visits> visits, List<Account> accounts, YearMonth current) {
        // El mes siguiente al primer pago tiene que haber terminado; antes no se sabe si volvio a cobrar.
        List<Account> eligible = accounts.stream()
            .filter(a -> a.firstPaid() != null && a.firstPaid().plusMonths(1).isBefore(current)).toList();
        return new FunnelView.Row(
            label,
            visits.stream().mapToLong(Visits::count).sum(),
            accounts.size(),
            accounts.stream().filter(a -> a.sent() || a.firstPaid() != null).count(),
            accounts.stream().filter(a -> a.firstPaid() != null).count(),
            eligible.size(),
            eligible.stream().filter(Account::secondMonth).count());
    }
}
