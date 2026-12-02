# Add project specific ProGuard rules here.

# jsch (and its com.jcraft.jsch.jce.*/com.jcraft.jsch.bc.* cipher/kex/mac/
# signature implementations) is driven almost entirely by Class.forName()
# on class names from its own config map, so R8 can't see those references
# statically - without this they'd just get stripped as "unused".
-keep class com.jcraft.jsch.** { *; }

# Only needed by jsch for ssh-ed25519/ssh-ed448 (see app/build.gradle.kts);
# same reflective-instantiation concern as above.
-keep class org.bouncycastle.** { *; }

# jsch optionally integrates with several libraries we deliberately don't
# depend on (SSH agent forwarding via JNA, log4j2, slf4j, local Unix
# sockets, Kerberos/GSSAPI) - R8 just needs to know that's fine.
-dontwarn com.sun.jna.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.slf4j.**
-dontwarn org.newsclub.net.unix.**
-dontwarn org.ietf.jgss.**

# bcprov-jdk18on references JNDI (javax.naming.*) for X.509/LDAP CRL
# lookups, which Android doesn't ship and we never use.
-dontwarn javax.naming.**

# OpenKeychain's small AIDL-based SSH Authentication API.
-keep class org.openintents.ssh.authentication.** { *; }

# Our Parcelables (SftpServer, SftpKey, SftpPassword, SftpOpenKeychainAuth)
# are read back via Parcel's own reflection on the CREATOR field name, which
# R8 has no static reference to find.
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
