#include "view_props.h"
#include <arkui/native_interface.h>
#include <arkui/native_node.h>
#include <Kuikly/Kuikly.h>
#include <cstring>

// 图片按控件大小解码（共享层 DecodeSize.kt 设置）。ArkUI 默认按原图解码，一张 4000×3000 的照片放在头像里也占 48 MB
static constexpr char kDecodeToView[] = "decodeToView";
// 读屏跳过这个节点和里面的所有内容（共享层 Accessibility.kt 的 hiddenFromReader 设置）："1" 跳过，"0" 恢复
static constexpr char kA11yHidden[] = "a11yHidden";

static ArkUI_NativeNodeAPI_1 *NodeApi() {
    static auto *api = reinterpret_cast<ArkUI_NativeNodeAPI_1 *>(
        OH_ArkUI_QueryModuleInterfaceByName(ARKUI_NATIVE_NODE, "ArkUI_NativeNodeAPI_1"));
    return api;
}

static void SetInt(ArkUI_NodeHandle node, ArkUI_NodeAttributeType attribute, int32_t value) {
    ArkUI_NumberValue number[] = {{.i32 = value}};
    ArkUI_AttributeItem item = {number, 1};
    NodeApi()->setAttribute(node, attribute, &item);
}

static bool OnSet(uint64_t, ArkUI_NodeHandle node, const char *key, KRAnyData value) {
    if (!NodeApi()) return false;
    if (strcmp(key, kDecodeToView) == 0) {
        SetInt(node, NODE_IMAGE_AUTO_RESIZE, 1);
        return true;
    }
    if (strcmp(key, kA11yHidden) == 0) {
        const char *text = KRAnyDataIsString(value) ? KRAnyDataGetString(value) : nullptr;
        if (text && strcmp(text, "1") == 0) SetInt(node, NODE_ACCESSIBILITY_MODE, ARKUI_ACCESSIBILITY_MODE_DISABLED_FOR_DESCENDANTS);
        else NodeApi()->resetAttribute(node, NODE_ACCESSIBILITY_MODE);
        return true;
    }
    return false;
}

// 节点会被复用给别的内容，要还原
static bool OnReset(uint64_t, ArkUI_NodeHandle node, const char *key) {
    if (!NodeApi()) return false;
    if (strcmp(key, kDecodeToView) == 0) {
        NodeApi()->resetAttribute(node, NODE_IMAGE_AUTO_RESIZE);
        return true;
    }
    if (strcmp(key, kA11yHidden) == 0) {
        NodeApi()->resetAttribute(node, NODE_ACCESSIBILITY_MODE);
        return true;
    }
    return false;
}

void RegisterViewProps() { KRRenderViewSetExternalPropHandlerV2(OnSet, OnReset); }
