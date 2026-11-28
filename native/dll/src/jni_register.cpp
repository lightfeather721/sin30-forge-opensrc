#include "jni_register.h"

#include "native_image.h"

#include <vector>

namespace sin30::jni {
namespace {

std::string to_utf8(JNIEnv* env, jstring text) {
    if (!text) return std::string();
    const char* chars = env->GetStringUTFChars(text, nullptr);
    if (!chars) return std::string();
    std::string out(chars);
    env->ReleaseStringUTFChars(text, chars);
    return out;
}

const char* primitive_descriptor(const std::string& name) {
    if (name == "boolean") return "Z";
    if (name == "byte") return "B";
    if (name == "char") return "C";
    if (name == "short") return "S";
    if (name == "int") return "I";
    if (name == "long") return "J";
    if (name == "float") return "F";
    if (name == "double") return "D";
    if (name == "void") return "V";
    return nullptr;
}

struct ClassReflector {
    jclass class_type = nullptr;
    jmethodID is_array = nullptr;
    jmethodID is_primitive = nullptr;
    jmethodID get_name = nullptr;
    jmethodID get_component = nullptr;

    bool bind(JNIEnv* env) {
        class_type = env->FindClass("java/lang/Class");
        if (!class_type) return false;
        is_array = env->GetMethodID(class_type, "isArray", "()Z");
        is_primitive = env->GetMethodID(class_type, "isPrimitive", "()Z");
        get_name = env->GetMethodID(class_type, "getName", "()Ljava/lang/String;");
        get_component = env->GetMethodID(class_type, "getComponentType", "()Ljava/lang/Class;");
        return is_array && is_primitive && get_name && get_component;
    }

    std::string descriptor(JNIEnv* env, jobject clazz) const {
        if (!clazz) return std::string();
        if (env->CallBooleanMethod(clazz, is_array)) {
            jobject component = env->CallObjectMethod(clazz, get_component);
            const std::string inner = descriptor(env, component);
            if (component) env->DeleteLocalRef(component);
            return "[" + inner;
        }
        auto* text = static_cast<jstring>(env->CallObjectMethod(clazz, get_name));
        std::string name = to_utf8(env, text);
        if (text) env->DeleteLocalRef(text);
        if (env->CallBooleanMethod(clazz, is_primitive)) {
            if (const char* primitive = primitive_descriptor(name)) return primitive;
            return std::string();
        }
        for (char& c : name) {
            if (c == '.') c = '/';
        }
        return "L" + name + ";";
    }
};

}  // namespace

std::size_t register_exported_natives(JNIEnv* env, jclass owner, HMODULE image,
                                      const char* symbol_prefix, std::string& error) {
    error.clear();
    if (!env || !owner || !image || !symbol_prefix) {
        error = "invalid arguments";
        return 0;
    }

    ClassReflector classes;
    if (!classes.bind(env) || env->ExceptionCheck()) {
        env->ExceptionClear();
        error = "java.lang.Class reflection is unavailable";
        return 0;
    }

    jclass method_type = env->FindClass("java/lang/reflect/Method");
    if (!method_type || env->ExceptionCheck()) {
        env->ExceptionClear();
        error = "java.lang.reflect.Method is unavailable";
        return 0;
    }
    jmethodID get_methods = env->GetMethodID(classes.class_type, "getDeclaredMethods",
                                             "()[Ljava/lang/reflect/Method;");
    jmethodID get_method_name = env->GetMethodID(method_type, "getName", "()Ljava/lang/String;");
    jmethodID get_parameters = env->GetMethodID(method_type, "getParameterTypes",
                                                "()[Ljava/lang/Class;");
    jmethodID get_return = env->GetMethodID(method_type, "getReturnType", "()Ljava/lang/Class;");
    jmethodID get_modifiers = env->GetMethodID(method_type, "getModifiers", "()I");
    if (!get_methods || !get_method_name || !get_parameters || !get_return || !get_modifiers) {
        env->ExceptionClear();
        error = "reflection entry points are missing";
        return 0;
    }

    auto* methods = static_cast<jobjectArray>(env->CallObjectMethod(owner, get_methods));
    if (!methods || env->ExceptionCheck()) {
        env->ExceptionClear();
        error = "getDeclaredMethods() failed";
        return 0;
    }

    constexpr jint kNativeModifier = 0x0100;
    std::vector<std::string> names;
    std::vector<std::string> signatures;
    std::vector<void*> entries;
    const jsize count = env->GetArrayLength(methods);
    names.reserve(static_cast<std::size_t>(count));
    signatures.reserve(static_cast<std::size_t>(count));
    entries.reserve(static_cast<std::size_t>(count));

    for (jsize i = 0; i < count; ++i) {
        jobject method = env->GetObjectArrayElement(methods, i);
        if (!method) continue;
        const jint modifiers = env->CallIntMethod(method, get_modifiers);
        if ((modifiers & kNativeModifier) == 0) {
            env->DeleteLocalRef(method);
            continue;
        }

        auto* raw_name = static_cast<jstring>(env->CallObjectMethod(method, get_method_name));
        std::string name = to_utf8(env, raw_name);
        if (raw_name) env->DeleteLocalRef(raw_name);

        void* target = sin30::image::export_address(image, (std::string(symbol_prefix) + name).c_str());
        if (!target) {
            env->DeleteLocalRef(method);
            continue;
        }

        auto* parameters = static_cast<jobjectArray>(env->CallObjectMethod(method, get_parameters));
        std::string signature = "(";
        if (parameters) {
            const jsize parameter_count = env->GetArrayLength(parameters);
            for (jsize p = 0; p < parameter_count; ++p) {
                jobject parameter = env->GetObjectArrayElement(parameters, p);
                signature += classes.descriptor(env, parameter);
                if (parameter) env->DeleteLocalRef(parameter);
            }
            env->DeleteLocalRef(parameters);
        }
        signature += ")";

        jobject return_type = env->CallObjectMethod(method, get_return);
        signature += classes.descriptor(env, return_type);
        if (return_type) env->DeleteLocalRef(return_type);
        env->DeleteLocalRef(method);

        if (signature.find('L') == std::string::npos && signature.size() < 3) {
            // A descriptor we could not build; skip it instead of registering junk.
            continue;
        }
        names.push_back(std::move(name));
        signatures.push_back(std::move(signature));
        entries.push_back(target);
    }

    if (names.empty()) {
        error = "the image exports none of the class's natives";
        return 0;
    }

    std::vector<JNINativeMethod> table(names.size());
    for (std::size_t i = 0; i < names.size(); ++i) {
        table[i].name = const_cast<char*>(names[i].c_str());
        table[i].signature = const_cast<char*>(signatures[i].c_str());
        table[i].fnPtr = entries[i];
    }

    const jint status = env->RegisterNatives(owner, table.data(), static_cast<jint>(table.size()));
    if (status != JNI_OK || env->ExceptionCheck()) {
        env->ExceptionClear();
        error = "RegisterNatives rejected the table";
        return 0;
    }
    return names.size();
}

}  // namespace sin30::jni
