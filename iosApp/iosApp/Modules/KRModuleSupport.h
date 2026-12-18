#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 原生 Module 公共工具（与 Android ModuleSupport / 鸿蒙 ModuleSupport.ets 对应）
/// 参数：Kotlin 传来的 JSON 字符串；回调：统一 JSON 字符串、主线程。
FOUNDATION_EXTERN NSDictionary *KRArgs(NSDictionary *args);
FOUNDATION_EXTERN KuiklyRenderCallback _Nullable KRCallback(NSDictionary *args);
FOUNDATION_EXTERN NSString *KRStr(id _Nullable v);
FOUNDATION_EXTERN NSString *KRJSONString(id obj);
FOUNDATION_EXTERN void KRReply(KuiklyRenderCallback _Nullable cb, NSDictionary *data);
FOUNDATION_EXTERN NSDictionary *KROk(NSDictionary * _Nullable extra);
FOUNDATION_EXTERN NSDictionary *KRFail(NSString *code, NSString *message);

NS_ASSUME_NONNULL_END
