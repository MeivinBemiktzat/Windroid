/* GetAdaptersAddresses with the flag sets Chromium/Electron use must return (not crash), also when the
 * system reports no interface (iphlpapi fix, tools/patch_wine_iphlpapi.py). */
#include <winsock2.h>
#include <iphlpapi.h>
#include <stdio.h>
#include <stdlib.h>
int main(void) {
    ULONG flags[] = { 0, GAA_FLAG_INCLUDE_GATEWAYS | GAA_FLAG_INCLUDE_PREFIX,
        GAA_FLAG_SKIP_ANYCAST | GAA_FLAG_SKIP_UNICAST | GAA_FLAG_SKIP_MULTICAST | GAA_FLAG_SKIP_FRIENDLY_NAME,
        GAA_FLAG_SKIP_DNS_SERVER | GAA_FLAG_SKIP_MULTICAST | GAA_FLAG_INCLUDE_PREFIX };
    ULONG fams[] = { AF_UNSPEC, AF_INET, AF_INET6 };
    for (int f = 0; f < 3; f++) for (int i = 0; i < 4; i++) {
        ULONG size = 0, r = GetAdaptersAddresses(fams[f], flags[i], NULL, NULL, &size);
        if (r == ERROR_BUFFER_OVERFLOW) {
            IP_ADAPTER_ADDRESSES *a = malloc(size);
            r = GetAdaptersAddresses(fams[f], flags[i], NULL, a, &size);
            for (IP_ADAPTER_ADDRESSES *p = r ? NULL : a; p; p = p->Next)
                for (IP_ADAPTER_UNICAST_ADDRESS *u = p->FirstUnicastAddress; u; u = u->Next) (void)u->Address;
            free(a);
        }
        printf("gaa fam=%lu flags=%#lx -> %lu\n", fams[f], flags[i], r);
    }
    printf("PASS net.adapters\n");
    return 0;
}
