package com.posadvance.platform.analytics.internal.repository;

import com.posadvance.platform.analytics.internal.entity.DashboardView;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/** Standalone Redis adapter. Existing Dashboard hash name/fields stay compatible.
 * A timed-out writer cannot publish after another owner acquired the lease. */
@Repository
public class RedisDashboardCache implements DashboardCache {
    private final StringRedisTemplate redis;
    private static final Duration LEASE_TIME = Duration.ofSeconds(10);
    private static final DefaultRedisScript<Long> PUBLISH = new DefaultRedisScript<>("""
        if redis.call('GET',KEYS[2]) ~= ARGV[1] then return 0 end
        redis.call('HSET',KEYS[1], '_class',ARGV[2], 'merchantId',ARGV[3],
          'merchantName',ARGV[4], 'availableBalance',ARGV[5], 'totalTransactions',ARGV[6],
          'aggregationVersion',ARGV[7], 'lastUpdatedAt',ARGV[8],
          'cachePolicyVersion',ARGV[9], 'sourceReadStartedAt',ARGV[10])
        redis.call('EXPIRE',KEYS[1],ARGV[11])
        return 1
        """,Long.class);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
        if redis.call('GET',KEYS[1]) == ARGV[1] then return redis.call('DEL',KEYS[1]) end
        return 0
        """,Long.class);
    public RedisDashboardCache(StringRedisTemplate redis) { this.redis=redis; }
    private String key(String merchant) { return "Dashboard:"+merchant; }
    private String lockKey(String merchant) { return key(merchant)+":rebuild-lock"; }
    @Override public Optional<Entry> read(String merchant) {
        Map<Object,Object> fields=redis.opsForHash().entries(key(merchant));
        if(fields.isEmpty()) return Optional.empty();
        try {
            DashboardView view=DashboardView.builder().merchantId(text(fields,"merchantId"))
                    .merchantName(text(fields,"merchantName"))
                    .availableBalance(new BigDecimal(text(fields,"availableBalance")))
                    .totalTransactions(Long.valueOf(text(fields,"totalTransactions")))
                    .aggregationVersion(number(fields,"aggregationVersion"))
                    .lastUpdatedAt(instant(fields,"lastUpdatedAt"))
                    .cachePolicyVersion(number(fields,"cachePolicyVersion"))
                    .sourceReadStartedAt(instant(fields,"sourceReadStartedAt")).build();
            Long ttl=redis.getExpire(key(merchant));
            return Optional.of(new Entry(view,ttl==null?-2:ttl));
        } catch (IllegalArgumentException | NullPointerException | java.time.DateTimeException invalidCache) {
            // Invalid/missing metadata is a cache miss, never a fabricated zero.
            return Optional.empty();
        }
    }
    private String text(Map<Object,Object> m,String key) {Object v=m.get(key);return v==null?null:v.toString();}
    private Integer number(Map<Object,Object> m,String key) {String v=text(m,key);return v==null?null:Integer.valueOf(v);}
    private Instant instant(Map<Object,Object> m,String key) {String v=text(m,key);return v==null?null:Instant.parse(v);}
    @Override public Lease acquire(String merchant) {
        String token=UUID.randomUUID().toString();long deadline=System.nanoTime()+Duration.ofSeconds(2).toNanos();
        do {
            if(Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lockKey(merchant),token,LEASE_TIME))) return new Lease(merchant,token);
            try {Thread.sleep(25);} catch(InterruptedException e) {Thread.currentThread().interrupt();throw new IllegalStateException("Dashboard rebuild interrupted",e);}
        } while(System.nanoTime()<deadline);
        throw new IllegalStateException("Dashboard rebuild busy; retry later");
    }
    @Override public DashboardView publish(DashboardView view,Lease lease) {
        if(!Objects.equals(view.getMerchantId(),lease.merchantId())) throw new IllegalArgumentException("Cache lease scope mismatch");
        Long written=redis.execute(PUBLISH,List.of(key(lease.merchantId()),lockKey(lease.merchantId())),
                lease.token(),DashboardView.class.getName(),view.getMerchantId(),view.getMerchantName(),
                view.getAvailableBalance().toPlainString(),view.getTotalTransactions().toString(),
                view.getAggregationVersion().toString(),view.getLastUpdatedAt().toString(),
                view.getCachePolicyVersion().toString(),view.getSourceReadStartedAt().toString(),Long.toString(MAX_AGE_SECONDS));
        if(!Long.valueOf(1).equals(written)) throw new IllegalStateException("Dashboard rebuild lease lost; snapshot discarded");
        return view;
    }
    @Override public void release(Lease lease) {redis.execute(RELEASE,List.of(lockKey(lease.merchantId())),lease.token());}
}
