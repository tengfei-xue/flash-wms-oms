package com.flash.gateway.route;

import com.alibaba.cloud.nacos.NacosConfigManager;
import com.alibaba.cloud.nacos.NacosConfigProperties;
import com.alibaba.nacos.api.config.listener.Listener;
import com.alibaba.nacos.api.exception.NacosException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.event.RefreshRoutesEvent;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Nacos动态路由支持
 *
 * @author 薛腾飞
 */
@Component
public class NacosRouteDefinitionRepository implements RouteDefinitionRepository {
    // 日志记录器
    private static final Logger log = LoggerFactory.getLogger(NacosRouteDefinitionRepository.class);
    // Nacos数据ID
    private static final String DATA_ID = "gateway.json";
    // 路由列表类型，这里使用TypeReference来反序列化JSON为RouteDefinition列表
    private static final TypeReference<List<RouteDefinition>> ROUTE_LIST_TYPE = new TypeReference<>() {};
    // 应用事件发布器
    private final ApplicationEventPublisher publisher;
    // Nacos配置管理器
    private final NacosConfigManager nacosConfigManager;
    // Nacos配置属性
    private final NacosConfigProperties nacosConfigProperties;
    // JSON工具
    private final ObjectMapper objectMapper;
    // 本地缓存的路由定义列表
    private volatile List<RouteDefinition> routeDefinitionCache = List.of();

    /**
     *  Nacos 配置变更回调专用异步线程池
     */
    private final Executor listenerExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "nacos-route-listener");
        t.setDaemon(true); // 设置为守护线程。保证在主线程退出时，线程池中的线程能够正常退出。
        return t;
    });

    public NacosRouteDefinitionRepository(ApplicationEventPublisher publisher,
                                          NacosConfigManager nacosConfigManager,
                                          NacosConfigProperties nacosConfigProperties) {
        this.publisher = publisher;
        this.nacosConfigManager = nacosConfigManager;
        this.nacosConfigProperties = nacosConfigProperties;
        this.objectMapper = new ObjectMapper()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false); // 忽略未知属性
        bootstrapRoutes(); // 引导启动：初始化时拉取一次 Nacos 路由，防止网关冷启动路由为空
        registerNacosListener(); // 注册 Nacos 配置监听：云端变更时在异步线程解析并原子替换本地缓存
    }

    /**
     * 引导启动：初始化时拉取一次 Nacos 路由，防止网关冷启动路由为空
     */
    private void bootstrapRoutes() {
        try {
            // 获取Nacos配置信息
            String configInfo = nacosConfigManager.getConfigService()
                    .getConfig(DATA_ID, nacosConfigProperties.getGroup(), 5000);
            // 解析路由并替换本地缓存
            replaceCache(parseRoutes(configInfo));
            log.info("[Nacos 路由 Bootstrap] 已加载 {} 条路由, dataId={}, group={}",
                    routeDefinitionCache.size(), DATA_ID, nacosConfigProperties.getGroup());
        } catch (Exception e) {
            log.error("[Nacos 路由 Bootstrap] 初始拉取失败, dataId={}", DATA_ID, e);
        }
    }

    /**
     * 注册 Nacos 配置监听：云端变更时在异步线程解析并原子替换本地缓存
     */
    private void registerNacosListener() {
        try {
            nacosConfigManager.getConfigService().addListener(
                    DATA_ID, nacosConfigProperties.getGroup(), new Listener() {
                        @Override
                        public Executor getExecutor() {
                            // 返回异步线程池
                            return listenerExecutor;
                        }

                        // 配置变更回调
                        @Override
                        public void receiveConfigInfo(String configInfo) {
                            try {
                                List<RouteDefinition> routes = parseRoutes(configInfo);
                                replaceCache(routes); // 原子替换本地缓存
                                log.info("[Nacos 路由热更新] 已替换 {} 条路由, dataId={}",
                                        routes.size(), DATA_ID);
                                publisher.publishEvent(new RefreshRoutesEvent( // 发布刷新路由事件
                                        NacosRouteDefinitionRepository.this));
                            } catch (Exception e) {
                                log.error("[Nacos 路由热更新] 解析失败, dataId={}", DATA_ID, e);
                            }
                        }
                    });
        } catch (NacosException e) {
            log.error("[Nacos 路由监听] 注册失败, dataId={}", DATA_ID, e);
        }
    }

    /**
     * 响应式读路由：直接返回内存缓存，无同步网络穿透
     * 触发时机：当网关需要获取路由时
     */
    @Override
    public Flux<RouteDefinition> getRouteDefinitions() {
        return Flux.fromIterable(routeDefinitionCache);
    }

    /**
     * 保存路由
     */
    @Override
    public Mono<Void> save(Mono<RouteDefinition> route) {
        return Mono.error(new UnsupportedOperationException("Nacos 动态路由只读，请通过 Nacos 控制台维护"));
    }

    /**
     * 删除路由
     */
    @Override
    public Mono<Void> delete(Mono<String> routeId) {
        return Mono.error(new UnsupportedOperationException("Nacos 动态路由只读，请通过 Nacos 控制台维护"));
    }

    /**
     *  解析路由 ，将Nacos配置信息解析为RouteDefinition列表
     */
    private List<RouteDefinition> parseRoutes(String configInfo) throws Exception {
        if (!StringUtils.hasText(configInfo)) {
            return new ArrayList<>();
        }
        List<RouteDefinition> routes = objectMapper.readValue(configInfo, ROUTE_LIST_TYPE);
        return routes != null ? routes : new ArrayList<>();
    }

    /**
     * 原子替换：通过一气呵成的指针切换实现无缝更新
     */
    private void replaceCache(List<RouteDefinition> routes) {
        // 使用 List.copyOf 确保线程安全与不可变性，瞬间完成引用切换
        this.routeDefinitionCache = List.copyOf(routes);
    }
}
