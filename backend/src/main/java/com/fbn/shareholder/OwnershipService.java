package com.fbn.shareholder;

import com.fbn.shareholder.ShareEntities.*;
import com.fbn.shareholder.ShareRepositories.*;
import com.fbn.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Read model for ownership. Percentages are ALWAYS computed from the share register (recorded, effective-dated
 * shareholdings); they are never stored or edited directly, and never derived from money invested.
 */
@Service
public class OwnershipService {
    private final ShareholdingRepository holdings;
    private final ShareClassRepository classes;
    private final ShareholderRepository shareholders;
    private final UserRepository users;

    public OwnershipService(ShareholdingRepository holdings, ShareClassRepository classes, ShareholderRepository shareholders,
                            UserRepository users) {
        this.holdings = holdings;
        this.classes = classes;
        this.shareholders = shareholders;
        this.users = users;
    }

    public record HolderPosition(UUID shareholderId, String shareholderCode, String name, long totalShares, long votingShares,
                                 long dividendShares, BigDecimal ownershipPercent, BigDecimal votingPercent,
                                 BigDecimal dividendPercent, BigDecimal paidUpValue) {}

    public record CapTable(LocalDate asOf, long totalShares, long totalVotingShares, BigDecimal paidUpCapital, List<HolderPosition> holders) {}

    @Transactional(readOnly = true)
    public CapTable capTable(LocalDate date) {
        Map<UUID, ShareClass> cls = classes.findAll().stream().collect(Collectors.toMap(ShareClass::getId, c -> c));
        List<Shareholding> rows = holdings.effectiveOn(date);
        Map<UUID, long[]> agg = new LinkedHashMap<>(); // total, voting, dividend
        Map<UUID, BigDecimal> paidUp = new HashMap<>();
        for (Shareholding h : rows) {
            ShareClass c = cls.get(h.getShareClassId());
            long[] a = agg.computeIfAbsent(h.getShareholderId(), k -> new long[3]);
            a[0] += h.getNumberOfShares();
            if (c.isVotingRights()) a[1] += h.getNumberOfShares();
            if (c.isDividendRights()) a[2] += h.getNumberOfShares();
            paidUp.merge(h.getShareholderId(), c.getFaceValue().multiply(BigDecimal.valueOf(h.getNumberOfShares())), BigDecimal::add);
        }
        long total = agg.values().stream().mapToLong(a -> a[0]).sum();
        long voting = agg.values().stream().mapToLong(a -> a[1]).sum();
        long dividend = agg.values().stream().mapToLong(a -> a[2]).sum();
        Map<UUID, Shareholder> shs = shareholders.findAllById(agg.keySet()).stream().collect(Collectors.toMap(Shareholder::getId, s -> s));
        List<HolderPosition> out = new ArrayList<>();
        agg.forEach((id, a) -> {
            Shareholder s = shs.get(id);
            String name = users.findById(s.getUserId()).map(u -> u.getFullName()).orElse(s.getShareholderCode());
            out.add(new HolderPosition(id, s.getShareholderCode(), name, a[0], a[1], a[2], pct(a[0], total), pct(a[1], voting),
                    pct(a[2], dividend), paidUp.getOrDefault(id, BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)));
        });
        out.sort(Comparator.comparing(HolderPosition::shareholderCode));
        BigDecimal capital = paidUp.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        return new CapTable(date, total, voting, capital, out);
    }

    /** Voting shares per shareholder at a record date. */
    @Transactional(readOnly = true)
    public Map<UUID, Long> votingSharesOn(LocalDate date) {
        Set<UUID> votingClasses = classes.findAll().stream().filter(ShareClass::isVotingRights).map(ShareClass::getId).collect(Collectors.toSet());
        Map<UUID, Long> m = new LinkedHashMap<>();
        for (Shareholding h : holdings.effectiveOn(date)) {
            if (votingClasses.contains(h.getShareClassId())) m.merge(h.getShareholderId(), h.getNumberOfShares(), Long::sum);
        }
        return m;
    }

    /** Dividend-entitled holdings per (shareholder, class) at a record date. */
    @Transactional(readOnly = true)
    public List<Shareholding> dividendHoldingsOn(LocalDate date) {
        Set<UUID> divClasses = classes.findAll().stream().filter(ShareClass::isDividendRights).map(ShareClass::getId).collect(Collectors.toSet());
        return holdings.effectiveOn(date).stream().filter(h -> divClasses.contains(h.getShareClassId())).toList();
    }

    public long sharesHeld(UUID shareholderId, UUID shareClassId, LocalDate date) {
        return holdings.effectiveOn(date).stream()
                .filter(h -> h.getShareholderId().equals(shareholderId) && h.getShareClassId().equals(shareClassId))
                .mapToLong(Shareholding::getNumberOfShares).sum();
    }

    public static BigDecimal pct(long part, long total) {
        if (total == 0) return BigDecimal.ZERO.setScale(4);
        return BigDecimal.valueOf(part).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP);
    }
}
