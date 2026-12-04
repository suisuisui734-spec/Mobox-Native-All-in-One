#include <jni.h>
#include <vulkan/vulkan.h>

#include <dlfcn.h>
#include <cerrno>
#include <cstring>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <unistd.h>
#include <cstdint>
#include <iomanip>
#include <sstream>
#include <string>
#include <vector>

#ifndef MOBOX_TARGET_ABI
#define MOBOX_TARGET_ABI "unknown"
#endif

namespace {
constexpr const char* kBuildId = "mobox-native-diagnostics-audio-sockets-3";
constexpr bool kWindowsLaunchImplemented = false;

std::string versionString(uint32_t version) {
    std::ostringstream out;
    out << VK_API_VERSION_MAJOR(version) << "."
        << VK_API_VERSION_MINOR(version) << "."
        << VK_API_VERSION_PATCH(version);
    return out.str();
}

const char* deviceTypeName(VkPhysicalDeviceType type) {
    switch (type) {
        case VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU: return "integrated";
        case VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU: return "discrete";
        case VK_PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU: return "virtual";
        case VK_PHYSICAL_DEVICE_TYPE_CPU: return "cpu";
        default: return "other";
    }
}

bool hasDeviceExtension(VkPhysicalDevice device,
                        PFN_vkEnumerateDeviceExtensionProperties enumerateExtensions,
                        const char* requestedName) {
    if (enumerateExtensions == nullptr || requestedName == nullptr) return false;
    uint32_t count = 0;
    VkResult result = enumerateExtensions(device, nullptr, &count, nullptr);
    if (result != VK_SUCCESS || count == 0) return false;
    std::vector<VkExtensionProperties> extensions(count);
    result = enumerateExtensions(device, nullptr, &count, extensions.data());
    if (result != VK_SUCCESS) return false;
    for (const auto& extension : extensions) {
        if (std::strcmp(extension.extensionName, requestedName) == 0) return true;
    }
    return false;
}

std::string probeVulkan() {
    void* loader = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    if (loader == nullptr) {
        const char* error = dlerror();
        return std::string("Vulkan loader unavailable: ") + (error ? error : "dlopen failed");
    }

    auto createInstance = reinterpret_cast<PFN_vkCreateInstance>(
            dlsym(loader, "vkCreateInstance"));
    auto getInstanceProcAddr = reinterpret_cast<PFN_vkGetInstanceProcAddr>(
            dlsym(loader, "vkGetInstanceProcAddr"));

    if (createInstance == nullptr || getInstanceProcAddr == nullptr) {
        dlclose(loader);
        return "Vulkan loader found, but required entry points are missing";
    }

    VkApplicationInfo applicationInfo{};
    applicationInfo.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    applicationInfo.pApplicationName = "Mobox Native diagnostics";
    applicationInfo.applicationVersion = VK_MAKE_VERSION(1, 0, 0);
    applicationInfo.pEngineName = "Mobox Native";
    applicationInfo.engineVersion = VK_MAKE_VERSION(1, 0, 0);
    applicationInfo.apiVersion = VK_API_VERSION_1_0;

    VkInstanceCreateInfo createInfo{};
    createInfo.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    createInfo.pApplicationInfo = &applicationInfo;

    VkInstance instance = VK_NULL_HANDLE;
    const VkResult createResult = createInstance(&createInfo, nullptr, &instance);
    if (createResult != VK_SUCCESS || instance == VK_NULL_HANDLE) {
        std::ostringstream out;
        out << "Vulkan loader present, vkCreateInstance failed with VkResult "
            << static_cast<int>(createResult);
        dlclose(loader);
        return out.str();
    }

    auto destroyInstance = reinterpret_cast<PFN_vkDestroyInstance>(
            getInstanceProcAddr(instance, "vkDestroyInstance"));
    auto enumeratePhysicalDevices = reinterpret_cast<PFN_vkEnumeratePhysicalDevices>(
            getInstanceProcAddr(instance, "vkEnumeratePhysicalDevices"));
    auto getPhysicalDeviceProperties = reinterpret_cast<PFN_vkGetPhysicalDeviceProperties>(
            getInstanceProcAddr(instance, "vkGetPhysicalDeviceProperties"));
    auto getPhysicalDeviceFeatures = reinterpret_cast<PFN_vkGetPhysicalDeviceFeatures>(
            getInstanceProcAddr(instance, "vkGetPhysicalDeviceFeatures"));
    auto getQueueFamilyProperties =
            reinterpret_cast<PFN_vkGetPhysicalDeviceQueueFamilyProperties>(
                    getInstanceProcAddr(instance, "vkGetPhysicalDeviceQueueFamilyProperties"));
    auto enumerateDeviceExtensions =
            reinterpret_cast<PFN_vkEnumerateDeviceExtensionProperties>(
                    getInstanceProcAddr(instance, "vkEnumerateDeviceExtensionProperties"));

    std::ostringstream out;
    if (enumeratePhysicalDevices == nullptr || getPhysicalDeviceProperties == nullptr) {
        out << "Vulkan instance created, but physical-device query functions are missing";
    } else {
        uint32_t count = 0;
        const VkResult countResult = enumeratePhysicalDevices(instance, &count, nullptr);
        if (countResult != VK_SUCCESS || count == 0) {
            out << "Vulkan instance created, but no physical GPU was enumerated (VkResult "
                << static_cast<int>(countResult) << ")";
        } else {
            std::vector<VkPhysicalDevice> devices(count);
            const VkResult devicesResult =
                    enumeratePhysicalDevices(instance, &count, devices.data());
            if (devicesResult != VK_SUCCESS) {
                out << "Vulkan physical-device enumeration failed with VkResult "
                    << static_cast<int>(devicesResult);
            } else {
                out << "Vulkan physical devices: " << count;
                for (uint32_t index = 0; index < count; ++index) {
                    VkPhysicalDeviceProperties properties{};
                    getPhysicalDeviceProperties(devices[index], &properties);
                    out << "\nGPU[" << index << "]: " << properties.deviceName
                        << "; type=" << deviceTypeName(properties.deviceType)
                        << "; vendor=0x" << std::hex << properties.vendorID
                        << "; device=0x" << properties.deviceID << std::dec
                        << "; api=" << versionString(properties.apiVersion)
                        << "; driver=" << versionString(properties.driverVersion);

                    if (getPhysicalDeviceFeatures != nullptr) {
                        VkPhysicalDeviceFeatures features{};
                        getPhysicalDeviceFeatures(devices[index], &features);
                        out << "; texture_compression_bc="
                            << (features.textureCompressionBC == VK_TRUE ? "yes" : "no")
                            << "; texture_compression_etc2="
                            << (features.textureCompressionETC2 == VK_TRUE ? "yes" : "no")
                            << "; texture_compression_astc_ldr="
                            << (features.textureCompressionASTC_LDR == VK_TRUE ? "yes" : "no");
                    }
                    if (getQueueFamilyProperties != nullptr) {
                        uint32_t queueCount = 0;
                        getQueueFamilyProperties(devices[index], &queueCount, nullptr);
                        std::vector<VkQueueFamilyProperties> queues(queueCount);
                        if (queueCount > 0) {
                            getQueueFamilyProperties(devices[index], &queueCount, queues.data());
                        }
                        bool graphicsQueue = false;
                        for (const auto& queue : queues) {
                            if ((queue.queueFlags & VK_QUEUE_GRAPHICS_BIT) != 0
                                    && queue.queueCount > 0) {
                                graphicsQueue = true;
                                break;
                            }
                        }
                        out << "; graphics_queue=" << (graphicsQueue ? "yes" : "no");
                    }

                    const bool hasSwapchain = hasDeviceExtension(devices[index],
                            enumerateDeviceExtensions, VK_KHR_SWAPCHAIN_EXTENSION_NAME);
                    const bool hasMaintenance5 = hasDeviceExtension(devices[index],
                            enumerateDeviceExtensions, "VK_KHR_maintenance5");
                    // This reports API promotion/extension visibility only, not the optional
                    // descriptor-indexing feature bits required by a specific Vulkan application.
                    const bool hasDescriptorIndexing = properties.apiVersion >= VK_API_VERSION_1_2
                            || hasDeviceExtension(devices[index], enumerateDeviceExtensions,
                                    "VK_EXT_descriptor_indexing");
                    const bool hasRobustness2 = hasDeviceExtension(devices[index],
                            enumerateDeviceExtensions, "VK_EXT_robustness2");
                    const bool hasPushDescriptor = hasDeviceExtension(devices[index],
                            enumerateDeviceExtensions, "VK_KHR_push_descriptor");
                    out << "; swapchain_extension=" << (hasSwapchain ? "yes" : "no")
                        << "; maintenance5_extension=" << (hasMaintenance5 ? "yes" : "no")
                        << "; descriptor_indexing_api_or_extension=" << (hasDescriptorIndexing ? "yes" : "no")
                        << "; robustness2_extension=" << (hasRobustness2 ? "yes" : "no")
                        << "; push_descriptor_extension=" << (hasPushDescriptor ? "yes" : "no");
                }
            }
        }
    }

    if (destroyInstance != nullptr) destroyInstance(instance, nullptr);
    dlclose(loader);
    return out.str();
}
}  // namespace

extern "C" JNIEXPORT jint JNICALL
Java_com_suisuisui_moboxnative_NativeEngine_nativeCreateUnixServerSocket(
        JNIEnv* env, jclass, jstring javaPath) {
    if (javaPath == nullptr) return -EINVAL;
    const char* path = env->GetStringUTFChars(javaPath, nullptr);
    if (path == nullptr) return -ENOMEM;
    const size_t pathLength = std::strlen(path);
    if (pathLength == 0 || pathLength >= sizeof(sockaddr_un::sun_path)) {
        env->ReleaseStringUTFChars(javaPath, path);
        return -ENAMETOOLONG;
    }

    const int server = ::socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (server < 0) {
        const int error = errno;
        env->ReleaseStringUTFChars(javaPath, path);
        return -error;
    }

    sockaddr_un address{};
    address.sun_family = AF_UNIX;
    std::memcpy(address.sun_path, path, pathLength + 1);
    int result = 0;
    if (::bind(server, reinterpret_cast<sockaddr*>(&address), sizeof(address)) != 0) {
        result = -errno;
    } else if (::chmod(path, S_IRUSR | S_IWUSR) != 0) {
        result = -errno;
        ::unlink(path);
    } else if (::listen(server, 8) != 0) {
        result = -errno;
        ::unlink(path);
    }
    env->ReleaseStringUTFChars(javaPath, path);
    if (result < 0) {
        ::close(server);
        return result;
    }
    return server;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_suisuisui_moboxnative_NativeEngine_nativeAcceptUnixSocket(
        JNIEnv*, jclass, jint serverFd) {
    const int client = ::accept4(serverFd, nullptr, nullptr, SOCK_CLOEXEC);
    return client < 0 ? -errno : client;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_suisuisui_moboxnative_NativeEngine_nativeBuildId(JNIEnv* env, jclass) {
    return env->NewStringUTF(kBuildId);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_suisuisui_moboxnative_NativeEngine_nativeTargetAbi(JNIEnv* env, jclass) {
    return env->NewStringUTF(MOBOX_TARGET_ABI);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_suisuisui_moboxnative_NativeEngine_nativeWindowsLaunchSupported(JNIEnv*, jclass) {
    return kWindowsLaunchImplemented ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_suisuisui_moboxnative_NativeEngine_nativeVulkanSummary(JNIEnv* env, jclass) {
    const std::string summary = probeVulkan();
    return env->NewStringUTF(summary.c_str());
}
