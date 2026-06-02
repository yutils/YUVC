//
// 由 yujing 创建于 2026年06月02日。
//

#ifndef PUPILMOBILE_PIPELINE_HELPER_H_H
#define PUPILMOBILE_PIPELINE_HELPER_H_H

#include "common_utils.h"

#include "IPipeline.h"

IPipeline *getPipeline(JNIEnv *env, jobject pipeline_obj);

#endif //PUPILMOBILE_PIPELINE_HELPER_H_H
