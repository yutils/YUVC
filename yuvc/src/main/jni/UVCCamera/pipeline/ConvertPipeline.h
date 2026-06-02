//
// 由 yujing 创建于 2026年06月02日。
//

#ifndef PUPILMOBILE_CONVERTPIPELINE_H
#define PUPILMOBILE_CONVERTPIPELINE_H

#include "libUVCCamera.h"
#include "AbstractBufferedPipeline.h"

class ConvertPipeline : virtual public AbstractBufferedPipeline {
private:
	const int target_pixel_format;
	convFunc_t mFrameConvFunc;
	void updateConvFunc();
protected:
	virtual void on_start();
	virtual void on_stop();
	virtual int handle_frame(uvc_frame_t *frame);
public:
	ConvertPipeline(const size_t &_data_bytes, const int &target_pixel_format = PIXEL_FORMAT_RAW);
	virtual ~ConvertPipeline();
};


#endif //PUPILMOBILE_CONVERTPIPELINE_H
