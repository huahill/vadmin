package io.github.huahill.flowkit.brand;

import java.io.Serializable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/// 定义宿主产品名称。登录页和默认外壳都显示这个名称。
///
/// 此配置只表达宿主应用的产品身份，不改变 Vaadin Aura 的视觉语言或组件样式。
@ConfigurationProperties("flowkit.brand")
public final class AdminBrandProperties implements Serializable {
    private String name = "FlowKit";

    public String getName() {
        if (name == null || name.isBlank()) {
            return "FlowKit";
        }
        return name.trim();
    }

    public void setName(String name) {
        this.name = name;
    }
}
