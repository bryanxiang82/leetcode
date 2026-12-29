// 206. Reverse Linked List
// https://leetcode.com/problems/reverse-linked-list/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        ListNode head = new ListNode(1, new ListNode(2, new ListNode(3, new ListNode(4, new ListNode(5)))));
        ListNode reversed = s.reverseList(head);
        while(reversed != null){
            System.out.print(reversed.val + " ");
            reversed = reversed.next;
        }
        
    }
    public ListNode reverseList(ListNode head) {
        ListNode prev = null;
        ListNode current = head;
        while(current != null){
            ListNode next = current.next;
            current.next = prev;
            prev = current;
            current = next;
        }
        return prev;
    }
}
