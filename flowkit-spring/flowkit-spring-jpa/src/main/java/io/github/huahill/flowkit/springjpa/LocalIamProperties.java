package io.github.huahill.flowkit.springjpa;

import org.springframework.boot.context.properties.ConfigurationProperties;

/// 本地 IAM 的表名前缀。未配置时为 {@code flowkit}，物理表名写成 {@code flowkit_users} 这一组。
@ConfigurationProperties("flowkit.local-iam")
public final class LocalIamProperties {
    private String tablePrefix = AccessControlTables.DEFAULT_CONFIGURED_PREFIX;

    public String getTablePrefix() {
        return tablePrefix;
    }

    public void setTablePrefix(String tablePrefix) {
        this.tablePrefix = tablePrefix;
    }

    public AccessControlTables tables() {
        return AccessControlTables.of(tablePrefix);
    }
}
