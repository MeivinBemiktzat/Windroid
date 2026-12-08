/* Stands in for a sub-installer that never finishes under Wine. */
#include <windows.h>
int main(void) { for (;;) Sleep(1000); }
