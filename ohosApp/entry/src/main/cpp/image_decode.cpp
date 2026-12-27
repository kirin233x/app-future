#include "image_decode.h"
#include <arkui/native_interface.h>
#include <arkui/native_node.h>
#include <Kuikly/Kuikly.h>
#include <cstring>

// 图片按控件大小解码（共享层 DecodeSize.kt 设置）。ArkUI 默认按原图解码，一张 4000×3000 的照片放在头像里也占 48 MB
static constexpr char kDecodeToView[] = "decodeToView";

static ArkUI_NativeNodeAPI_1 *NodeApi() {
    static auto *api = reinterpret_cast<ArkUI_NativeNodeAPI_1 *>(
        OH_ArkUI_QueryModuleInterfaceByName(ARKUI_NATIVE_NODE, "ArkUI_NativeNodeAPI_1"));
    return api;
}

static bool OnSet(uint64_t, ArkUI_NodeHandle node, const char *key, KRAnyData) {
    if (strcmp(key, kDecodeToView) != 0 || !NodeApi()) return false;
    ArkUI_NumberValue on[] = {{.i32 = 1}};
    ArkUI_AttributeItem item = {on, 1};
    NodeApi()->setAttribute(node, NODE_IMAGE_AUTO_RESIZE, &item);
    return true;
}

// 节点会被复用给别的图片，要还原
static bool OnReset(uint64_t, ArkUI_NodeHandle node, const char *key) {
    if (strcmp(key, kDecodeToView) != 0 || !NodeApi()) return false;
    NodeApi()->resetAttribute(node, NODE_IMAGE_AUTO_RESIZE);
    return true;
}

void RegisterImageDecode() { KRRenderViewSetExternalPropHandlerV2(OnSet, OnReset); }
