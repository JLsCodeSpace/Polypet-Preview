package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.ServiceKey;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** 内核的全局服务注册表，允许不同线程注册、查找和撤销服务。 */
final class ServiceRegistry {
    private final Map<String, Registration> services = new HashMap<>();
    private final Runnable onChange;

    ServiceRegistry(Runnable onChange) {
        this.onChange = Objects.requireNonNull(onChange);
    }

    /** 注册一个服务，返回只撤销本次注册的句柄。服务名重复或对象类型不符时抛出异常。 */
    <T> Disposable provide(String owner, ServiceKey<T> key, T service) {
        Objects.requireNonNull(key, "服务键不能为 null");
        if (!key.type().isInstance(service)) {
            throw new IllegalArgumentException("服务 " + key.name() + " 的实现必须是 " + key.type().getName() + " 的实例");
        }
        Registration registration = new Registration(owner, key, service);
        synchronized (this) {
            if (services.putIfAbsent(key.name(), registration) != null) {
                throw new IllegalStateException("服务已注册：" + key.name());
            }
        }
        onChange.run();
        return () -> withdraw(key.name(), registration);
    }

    /** 按服务名和类型查找服务。没有匹配的服务时返回空。 */
    static <T> Optional<T> lookup(Map<String, Registration> available, ServiceKey<T> key) {
        Objects.requireNonNull(key, "服务键不能为 null");
        Registration registration = available.get(key.name());
        if (registration == null || !registration.key.equals(key)) {
            return Optional.empty();
        }
        return Optional.of(key.type().cast(registration.service));
    }

    /** 依赖解析使用同一时刻的注册表视图。 */
    synchronized Map<String, Registration> snapshot() {
        return Map.copyOf(services);
    }

    synchronized void clear() {
        services.clear();
    }

    private void withdraw(String name, Registration registration) {
        boolean removed;
        synchronized (this) {
            removed = services.remove(name, registration);
        }
        if (removed) {
            onChange.run();
        }
    }

    // 用对象身份区分每次注册，即使同一个服务对象撤销后又被注册。
    static final class Registration {
        private final String owner;
        private final ServiceKey<?> key;
        private final Object service;

        private Registration(String owner, ServiceKey<?> key, Object service) {
            this.owner = owner;
            this.key = key;
            this.service = service;
        }

        String owner() {
            return owner;
        }
    }
}
