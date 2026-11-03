#include <aaudio/AAudio.h>
#include <jni.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstring>
#include <mutex>
#include <sstream>
#include <vector>
#include <dlfcn.h>
#include <time.h>

namespace {
std::mutex outputMutex;
constexpr uint32_t kPcmQueueFrames = 16'384; // power of two, ~340 ms at 48 kHz

struct PcmOutput {
    AAudioStream* stream = nullptr;
    std::vector<uint8_t> queue;
    int32_t frameBytes = 0;
    int32_t sampleRate = 0;
    int32_t channels = 0;
    std::atomic<uint64_t> readFrames{0};
    std::atomic<uint64_t> writtenFrames{0};
    std::atomic<uint64_t> presentedFrames{0};
    std::atomic<uint64_t> underrunFrames{0};
    std::atomic<uint64_t> lastContentStreamFrame{0};
    uint64_t lastReportedPlayed = 0; // accessed only under outputMutex
    std::atomic<bool> endOfStream{false};
    bool started = false;
    std::atomic<aaudio_result_t> error{AAUDIO_OK};
};

PcmOutput* exclusiveOutput = nullptr;

void copyFromQueue(PcmOutput* output, uint64_t frameIndex, uint8_t* target, uint32_t frames) {
    const uint32_t start = static_cast<uint32_t>(frameIndex) & (kPcmQueueFrames - 1);
    const uint32_t first = std::min(frames, kPcmQueueFrames - start);
    const size_t offset = static_cast<size_t>(start) * output->frameBytes;
    std::memcpy(target, output->queue.data() + offset, static_cast<size_t>(first) * output->frameBytes);
    if (first < frames) {
        std::memcpy(target + static_cast<size_t>(first) * output->frameBytes, output->queue.data(),
                    static_cast<size_t>(frames - first) * output->frameBytes);
    }
}

aaudio_data_callback_result_t pcmDataCallback(
        AAudioStream*, void* userData, void* audioData, int32_t numFrames) {
    auto* output = static_cast<PcmOutput*>(userData);
    auto* target = static_cast<uint8_t*>(audioData);
    const uint64_t read = output->readFrames.load(std::memory_order_relaxed);
    const uint64_t written = output->writtenFrames.load(std::memory_order_acquire);
    const uint32_t available = static_cast<uint32_t>(std::min<uint64_t>(written - read, kPcmQueueFrames));
    const uint32_t copied = std::min<uint32_t>(available, static_cast<uint32_t>(numFrames));
    if (copied > 0) {
        copyFromQueue(output, read, target, copied);
        output->lastContentStreamFrame.store(output->presentedFrames.load(std::memory_order_relaxed) + copied,
                                             std::memory_order_release);
    }
    if (copied < static_cast<uint32_t>(numFrames)) {
        std::memset(target + static_cast<size_t>(copied) * output->frameBytes, 0,
                    static_cast<size_t>(numFrames - copied) * output->frameBytes);
        if (!output->endOfStream.load(std::memory_order_acquire)) {
            output->underrunFrames.fetch_add(numFrames - copied, std::memory_order_relaxed);
        }
    }
    output->readFrames.store(read + copied, std::memory_order_release);
    output->presentedFrames.fetch_add(numFrames, std::memory_order_relaxed);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

void pcmErrorCallback(AAudioStream*, void* userData, aaudio_result_t error) {
    static_cast<PcmOutput*>(userData)->error.store(error, std::memory_order_release);
}

void closeExclusiveOutputLocked() {
    if (exclusiveOutput != nullptr) {
        if (exclusiveOutput->stream != nullptr) {
            AAudioStream_requestStop(exclusiveOutput->stream);
            AAudioStream_close(exclusiveOutput->stream);
        }
        delete exclusiveOutput;
        exclusiveOutput = nullptr;
    }
}
const char* formatName(aaudio_format_t format) {
    switch (format) {
        case AAUDIO_FORMAT_PCM_I16: return "PCM 16-bit";
        case AAUDIO_FORMAT_PCM_FLOAT: return "PCM float";
        case AAUDIO_FORMAT_PCM_I24_PACKED: return "PCM 24-bit";
        case AAUDIO_FORMAT_PCM_I32: return "PCM 32-bit";
        case AAUDIO_FORMAT_UNSPECIFIED: return "không xác định";
        default: return "format khác";
    }
}

std::string result(
        bool attempted,
        bool exclusive,
        int32_t sampleRate,
        int32_t channels,
        aaudio_format_t format,
        const std::string& message) {
    std::ostringstream output;
    output << (attempted ? "1" : "0") << '|'
           << (exclusive ? "1" : "0") << '|'
           << sampleRate << '|'
           << channels << '|'
           << formatName(format) << '|'
           << message;
    return output.str();
}

// Timestamp describes presentation, unlike the application queue read pointer.
uint64_t hardwareFrames(PcmOutput* output) {
    int64_t position = 0;
    int64_t time = 0;
    if (AAudioStream_getTimestamp(output->stream, CLOCK_MONOTONIC, &position, &time) == AAUDIO_OK) {
        return static_cast<uint64_t>(std::max<int64_t>(0, position));
    }
    // Keep the stream alive while trailing silence advances through the hardware buffer.
    const int64_t conservative = AAudioStream_getFramesRead(output->stream) -
                                 AAudioStream_getBufferCapacityInFrames(output->stream);
    return static_cast<uint64_t>(std::max<int64_t>(0, conservative));
}

uint64_t playedContent(PcmOutput* output) {
    const uint64_t consumed = output->readFrames.load(std::memory_order_acquire);
    const uint64_t lastContent = output->lastContentStreamFrame.load(std::memory_order_acquire);
    const uint64_t presented = hardwareFrames(output);
    const uint64_t gap = lastContent > consumed ? lastContent - consumed : 0;
    output->lastReportedPlayed = std::max(output->lastReportedPlayed,
                                         std::min(consumed, presented > gap ? presented - gap : 0));
    return output->lastReportedPlayed;
}

int32_t hardwareProperty(AAudioStream* stream, const char* name) {
    // API34 symbols must not be linked directly: min Android version is 26.
    using Getter = int32_t (*)(AAudioStream*);
    auto getter = reinterpret_cast<Getter>(dlsym(RTLD_DEFAULT, name));
    return getter != nullptr ? getter(stream) : 0;
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveProbe_00024NativeBridge_probe(
        JNIEnv* env,
        jobject /* thiz */,
        jint deviceId,
        jint requestedSampleRate,
        jint requestedChannels) {
    AAudioStreamBuilder* builder = nullptr;
    aaudio_result_t status = AAudio_createStreamBuilder(&builder);
    if (status != AAUDIO_OK || builder == nullptr) {
        return env->NewStringUTF(result(false, false, 0, 0, AAUDIO_FORMAT_UNSPECIFIED,
            std::string("Không tạo được AAudio builder: ") + AAudio_convertResultToText(status)).c_str());
    }

    AAudioStreamBuilder_setDirection(builder, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setSharingMode(builder, AAUDIO_SHARING_MODE_EXCLUSIVE);
    AAudioStreamBuilder_setPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    AAudioStreamBuilder_setDeviceId(builder, deviceId);
    AAudioStreamBuilder_setFormat(builder, AAUDIO_FORMAT_PCM_I16);
    if (requestedSampleRate > 0) AAudioStreamBuilder_setSampleRate(builder, requestedSampleRate);
    if (requestedChannels == 1 || requestedChannels == 2) AAudioStreamBuilder_setChannelCount(builder, requestedChannels);

    AAudioStream* stream = nullptr;
    status = AAudioStreamBuilder_openStream(builder, &stream);
    AAudioStreamBuilder_delete(builder);
    if (status != AAUDIO_OK || stream == nullptr) {
        return env->NewStringUTF(result(true, false, 0, 0, AAUDIO_FORMAT_UNSPECIFIED,
            std::string("Android từ chối stream exclusive: ") + AAudio_convertResultToText(status)).c_str());
    }

    const int32_t sampleRate = AAudioStream_getSampleRate(stream);
    const int32_t channels = AAudioStream_getChannelCount(stream);
    const aaudio_format_t format = AAudioStream_getFormat(stream);
    const bool exclusive = AAudioStream_getSharingMode(stream) == AAUDIO_SHARING_MODE_EXCLUSIVE;
    const std::string message = exclusive
        ? "Android đã cấp stream EXCLUSIVE; đây là tiền đề kỹ thuật, chưa tự xác nhận bit-perfect toàn chuỗi"
        : "Android chỉ cấp shared/mixer stream";
    AAudioStream_close(stream);
    return env->NewStringUTF(result(true, exclusive, sampleRate, channels, format, message).c_str());
}

// Deliberately uses its own local stream and native memory.  It never touches
// the Media3 sink or a Java ByteBuffer, so it is safe as an AAudio capability
// stress check while the production player continues to use AudioTrack.
extern "C" JNIEXPORT jstring JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveProbe_00024NativeBridge_stabilityCheck(
        JNIEnv* env,
        jobject /* thiz */,
        jint deviceId,
        jint requestedSampleRate,
        jint requestedChannels,
        jint durationMs) {
    AAudioStreamBuilder* builder = nullptr;
    aaudio_result_t status = AAudio_createStreamBuilder(&builder);
    if (status != AAUDIO_OK || builder == nullptr) {
        return env->NewStringUTF(result(false, false, 0, 0, AAUDIO_FORMAT_UNSPECIFIED,
            std::string("Không tạo được AAudio builder: ") + AAudio_convertResultToText(status)).c_str());
    }
    AAudioStreamBuilder_setDirection(builder, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setSharingMode(builder, AAUDIO_SHARING_MODE_EXCLUSIVE);
    AAudioStreamBuilder_setPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    AAudioStreamBuilder_setDeviceId(builder, deviceId);
    AAudioStreamBuilder_setFormat(builder, AAUDIO_FORMAT_PCM_I16);
    if (requestedSampleRate > 0) AAudioStreamBuilder_setSampleRate(builder, requestedSampleRate);
    if (requestedChannels == 1 || requestedChannels == 2) AAudioStreamBuilder_setChannelCount(builder, requestedChannels);

    AAudioStream* stream = nullptr;
    status = AAudioStreamBuilder_openStream(builder, &stream);
    AAudioStreamBuilder_delete(builder);
    if (status != AAUDIO_OK || stream == nullptr) {
        return env->NewStringUTF(result(true, false, 0, 0, AAUDIO_FORMAT_UNSPECIFIED,
            std::string("Android từ chối stream exclusive: ") + AAudio_convertResultToText(status)).c_str());
    }
    const int32_t sampleRate = AAudioStream_getSampleRate(stream);
    const int32_t channels = AAudioStream_getChannelCount(stream);
    const aaudio_format_t format = AAudioStream_getFormat(stream);
    const bool exclusive = AAudioStream_getSharingMode(stream) == AAUDIO_SHARING_MODE_EXCLUSIVE;
    if (!exclusive) {
        AAudioStream_close(stream);
        return env->NewStringUTF(result(true, false, sampleRate, channels, format,
            "Android chỉ cấp shared/mixer stream").c_str());
    }
    status = AAudioStream_requestStart(stream);
    if (status != AAUDIO_OK) {
        AAudioStream_close(stream);
        return env->NewStringUTF(result(true, true, sampleRate, channels, format,
            std::string("Không khởi động được stream: ") + AAudio_convertResultToText(status)).c_str());
    }

    const int32_t framesPerWrite = std::max(AAudioStream_getFramesPerBurst(stream) * 2, 192);
    std::vector<int16_t> silence(static_cast<size_t>(framesPerWrite) * channels, 0);
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(std::clamp(durationMs, 1'000, 20'000));
    int64_t framesWritten = 0;
    std::string failure;
    while (std::chrono::steady_clock::now() < deadline) {
        const aaudio_result_t written = AAudioStream_write(stream, silence.data(), framesPerWrite, 20 * 1000 * 1000);
        if (written < 0) {
            failure = AAudio_convertResultToText(written);
            break;
        }
        framesWritten += written;
    }
    AAudioStream_requestStop(stream);
    AAudioStream_close(stream);
    std::ostringstream message;
    if (failure.empty()) message << "Stability OK: " << (durationMs / 1000) << " giây · " << framesWritten << " frames silence";
    else message << "Stability lỗi khi ghi PCM: " << failure << " · " << framesWritten << " frames";
    return env->NewStringUTF(result(true, failure.empty(), sampleRate, channels, format, message.str()).c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveOutput_00024NativeBridge_open(
        JNIEnv* env,
        jobject /* thiz */,
        jint deviceId,
        jint sampleRate,
        jint channels,
        jint encoding) {
    std::lock_guard<std::mutex> lock(outputMutex);
    closeExclusiveOutputLocked();
    AAudioStreamBuilder* builder = nullptr;
    aaudio_result_t status = AAudio_createStreamBuilder(&builder);
    if (status != AAUDIO_OK || builder == nullptr) {
        return env->NewStringUTF(result(false, false, 0, 0, AAUDIO_FORMAT_UNSPECIFIED,
            std::string("Không tạo được AAudio builder: ") + AAudio_convertResultToText(status)).c_str());
    }
    AAudioStreamBuilder_setDirection(builder, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setSharingMode(builder, AAUDIO_SHARING_MODE_EXCLUSIVE);
    AAudioStreamBuilder_setPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    AAudioStreamBuilder_setDeviceId(builder, deviceId);
    const auto requestedFormat = static_cast<aaudio_format_t>(encoding);
    const int32_t sampleBytes = encoding == AAUDIO_FORMAT_PCM_I16 ? 2 :
                               encoding == AAUDIO_FORMAT_PCM_I24_PACKED ? 3 :
                               (encoding == AAUDIO_FORMAT_PCM_FLOAT || encoding == AAUDIO_FORMAT_PCM_I32) ? 4 : 0;
    if (sampleBytes == 0 || deviceId <= 0 || sampleRate <= 0 || channels < 1 || channels > 2) {
        AAudioStreamBuilder_delete(builder);
        return env->NewStringUTF(result(false, false, 0, 0, AAUDIO_FORMAT_UNSPECIFIED, "PCM/device không hợp lệ").c_str());
    }
    AAudioStreamBuilder_setFormat(builder, requestedFormat);
    AAudioStreamBuilder_setSampleRate(builder, sampleRate);
    AAudioStreamBuilder_setChannelCount(builder, channels);
    auto* output = new PcmOutput();
    AAudioStreamBuilder_setDataCallback(builder, pcmDataCallback, output);
    AAudioStreamBuilder_setErrorCallback(builder, pcmErrorCallback, output);
    status = AAudioStreamBuilder_openStream(builder, &output->stream);
    AAudioStreamBuilder_delete(builder);
    if (status != AAUDIO_OK || output->stream == nullptr) {
        delete output;
        return env->NewStringUTF(result(true, false, 0, 0, AAUDIO_FORMAT_UNSPECIFIED,
            std::string("Android từ chối AAudio PCM exclusive: ") + AAudio_convertResultToText(status)).c_str());
    }
    const int32_t actualRate = AAudioStream_getSampleRate(output->stream);
    const int32_t actualChannels = AAudioStream_getChannelCount(output->stream);
    const aaudio_format_t actualFormat = AAudioStream_getFormat(output->stream);
    const bool exclusive = AAudioStream_getSharingMode(output->stream) == AAUDIO_SHARING_MODE_EXCLUSIVE;
    if (!exclusive || actualRate != sampleRate || actualChannels != channels || actualFormat != requestedFormat ||
        AAudioStream_getDeviceId(output->stream) != deviceId) {
        AAudioStream_close(output->stream);
        delete output;
        return env->NewStringUTF(result(true, false, actualRate, actualChannels, actualFormat,
            "Android không cấp đúng exclusive USB device/rate/channels/encoding đã yêu cầu").c_str());
    }
    output->sampleRate = actualRate;
    output->channels = actualChannels;
    output->frameBytes = actualChannels * sampleBytes;
    output->queue.resize(static_cast<size_t>(kPcmQueueFrames) * output->frameBytes);
    exclusiveOutput = output;
    return env->NewStringUTF(result(true, true, actualRate, actualChannels, actualFormat,
        "AAudio PCM exclusive callback queue sẵn sàng").c_str());
}

extern "C" JNIEXPORT jint JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveOutput_00024NativeBridge_write(
        JNIEnv* env,
        jobject /* thiz */,
        jbyteArray buffer,
        jint offsetBytes,
        jint byteCount,
        jint bytesPerFrame) {
    std::lock_guard<std::mutex> lock(outputMutex);
    if (exclusiveOutput == nullptr || buffer == nullptr || bytesPerFrame <= 0 || byteCount <= 0) return -1;
    if (exclusiveOutput->error.load(std::memory_order_acquire) != AAUDIO_OK ||
        bytesPerFrame != exclusiveOutput->frameBytes) return -1;
    const jsize capacity = env->GetArrayLength(buffer);
    if (offsetBytes < 0 || offsetBytes >= capacity) return -1;
    const jint safeBytes = std::min<jint>(byteCount, capacity - offsetBytes);
    const uint32_t requestedFrames = safeBytes / bytesPerFrame;
    const uint64_t written = exclusiveOutput->writtenFrames.load(std::memory_order_relaxed);
    const uint64_t read = exclusiveOutput->readFrames.load(std::memory_order_acquire);
    const uint32_t queued = static_cast<uint32_t>(std::min<uint64_t>(written - read, kPcmQueueFrames));
    const uint32_t frames = std::min<uint32_t>(requestedFrames, kPcmQueueFrames - queued);
    if (frames == 0) return 0;
    const uint32_t start = static_cast<uint32_t>(written) & (kPcmQueueFrames - 1);
    const uint32_t first = std::min(frames, kPcmQueueFrames - start);
    env->GetByteArrayRegion(buffer, offsetBytes, static_cast<jsize>(first * bytesPerFrame),
                            reinterpret_cast<jbyte*>(exclusiveOutput->queue.data() + static_cast<size_t>(start) * bytesPerFrame));
    if (first < frames) {
        env->GetByteArrayRegion(buffer, offsetBytes + static_cast<jint>(first * bytesPerFrame),
                                static_cast<jsize>((frames - first) * bytesPerFrame),
                                reinterpret_cast<jbyte*>(exclusiveOutput->queue.data()));
    }
    exclusiveOutput->writtenFrames.store(written + frames, std::memory_order_release);
    return static_cast<jint>(frames * bytesPerFrame);
}

extern "C" JNIEXPORT jint JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveOutput_00024NativeBridge_play(
        JNIEnv*, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(outputMutex);
    if (exclusiveOutput == nullptr || exclusiveOutput->stream == nullptr) return AAUDIO_ERROR_INVALID_STATE;
    if (exclusiveOutput->started) return AAUDIO_OK;
    const uint64_t queued = exclusiveOutput->writtenFrames.load(std::memory_order_acquire) -
                            exclusiveOutput->readFrames.load(std::memory_order_acquire);
    const uint64_t threshold = std::min<uint64_t>(kPcmQueueFrames / 2, exclusiveOutput->sampleRate / 20);
    if (queued < threshold && !exclusiveOutput->endOfStream.load(std::memory_order_acquire)) return AAUDIO_OK;
    const auto status = AAudioStream_requestStart(exclusiveOutput->stream);
    exclusiveOutput->started = status == AAUDIO_OK;
    return status;
}

extern "C" JNIEXPORT void JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveOutput_00024NativeBridge_pause(
        JNIEnv*, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(outputMutex);
    if (exclusiveOutput != nullptr && exclusiveOutput->stream != nullptr) {
        AAudioStream_requestPause(exclusiveOutput->stream);
        exclusiveOutput->started = false;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveOutput_00024NativeBridge_close(
        JNIEnv*, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(outputMutex);
    closeExclusiveOutputLocked();
}

extern "C" JNIEXPORT jlong JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveOutput_00024NativeBridge_framesRead(
        JNIEnv*, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(outputMutex);
    return exclusiveOutput == nullptr ? 0 : exclusiveOutput->readFrames.load(std::memory_order_acquire);
}

extern "C" JNIEXPORT jlong JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveOutput_00024NativeBridge_framesWritten(
        JNIEnv*, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(outputMutex);
    return exclusiveOutput == nullptr ? 0 : exclusiveOutput->writtenFrames.load(std::memory_order_acquire);
}

extern "C" JNIEXPORT void JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveOutput_00024NativeBridge_endOfStream(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(outputMutex);
    if (exclusiveOutput != nullptr) exclusiveOutput->endOfStream.store(true, std::memory_order_release);
}

extern "C" JNIEXPORT jlong JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveOutput_00024NativeBridge_playedContentFrames(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(outputMutex);
    return exclusiveOutput == nullptr ? 0 : static_cast<jlong>(playedContent(exclusiveOutput));
}

extern "C" JNIEXPORT jstring JNICALL
Java_hires_vppdangngoan_vthiresaudio_playback_nativeaudio_AAudioExclusiveOutput_00024NativeBridge_status(
        JNIEnv* env, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(outputMutex);
    if (exclusiveOutput == nullptr) return env->NewStringUTF("closed|0|0|0|0");
    const uint64_t queued = exclusiveOutput->writtenFrames.load(std::memory_order_acquire) -
                            exclusiveOutput->readFrames.load(std::memory_order_acquire);
    std::ostringstream value;
    value << AAudio_convertResultToText(exclusiveOutput->error.load(std::memory_order_acquire)) << '|'
          << exclusiveOutput->underrunFrames.load(std::memory_order_acquire) << '|'
          << queued << '|'
          << exclusiveOutput->presentedFrames.load(std::memory_order_acquire) << '|'
          << AAudioStream_getDeviceId(exclusiveOutput->stream) << '|'
          << exclusiveOutput->writtenFrames.load(std::memory_order_acquire) - playedContent(exclusiveOutput) << '|'
          << hardwareProperty(exclusiveOutput->stream, "AAudioStream_getHardwareSampleRate") << '|'
          << hardwareProperty(exclusiveOutput->stream, "AAudioStream_getHardwareChannelCount") << '|'
          << hardwareProperty(exclusiveOutput->stream, "AAudioStream_getHardwareFormat");
    return env->NewStringUTF(value.str().c_str());
}
